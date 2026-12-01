const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const express = require('express');
const db = require('../config/db');
const fees = require('../config/fees');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { uploadClearance, getUploadRelativePath, UPLOADS_ROOT } = require('../middleware/uploadMiddleware');
const { writeAuditLog } = require('../services/auditLogService');
const certificateService = require('../services/certificateService');
const notificationService = require('../services/notificationService');
const { isValidUuid, unlinkFilesSafe } = require('../utils/validators');

const router = express.Router();

const RESIDENT_COLUMNS = `
    "requestId", "userId", "documentType", "controlNumber", purpose, "deliveryMethod",
    fee, status, "paymentStatus", "paymentMethod", "paymentOrNumber", "rejectionReason",
    "businessName", "businessAddress", "businessType", "isWalkIn",
    "purokClearanceUrl", "purokClearanceVerified", "purokClearanceVerifiedBy",
    "purokClearanceVerifiedAt", "certificateUrl", "processedBy", "createdAt", "completedAt"
`;

// Staff/Admin safe join columns — strictly excludes passwordHash, ctcNumber, ctcOrNumber, disabilities
const STAFF_JOIN_SELECT = `
    SELECT d.*,
           p."fullName" AS "residentName",
           p.purok AS "residentPurok",
           p.email AS "residentEmail",
           p."mobileNumber" AS "residentMobile"
    FROM "documentRequests" d
    JOIN profiles p ON p.id = d."userId"
`;

const ALLOWED_STATUSES = new Set(['pending', 'processing', 'ready', 'completed', 'rejected']);
const ALLOWED_DELIVERY_METHODS = new Set(['pickup', 'email', 'both']);
const ALLOWED_PAYMENT_METHODS = new Set(['cash', 'debit_card', 'credit_card', 'waived', 'demo']);

const ALLOWED_TRANSITIONS = {
    pending: new Set(['pending', 'processing', 'rejected']),
    processing: new Set(['processing', 'ready', 'rejected']),
    ready: new Set(['ready', 'completed']),
    completed: new Set(['completed']),
    rejected: new Set(['rejected'])
};

function generateControlNumber(documentType) {
    const clean = (documentType || 'DOC').replace(/[^A-Za-z0-9]/g, '');
    const prefix = (clean.slice(0, 4) || 'DOC').toUpperCase();
    const rand3 = String(crypto.randomInt(100, 1000));
    return `${prefix}-${Date.now()}${rand3}`;
}

function listDocumentTypes(_req, res) {
    const list = Object.keys(fees).map((type) => ({
        documentType: type,
        fee: fees[type]
    }));
    return res.json(list);
}

async function fetchStaffDocumentById(requestId) {
    const result = await db.query(
        `${STAFF_JOIN_SELECT} WHERE d."requestId" = $1`,
        [requestId]
    );
    return result.rows[0] || null;
}

router.get('/types', authenticateToken, listDocumentTypes);

router.get('/', authenticateToken, async (req, res) => {
    try {
        const statusFilter = typeof req.query.status === 'string' && req.query.status.trim()
            ? req.query.status.trim().toLowerCase()
            : null;

        if (statusFilter && !ALLOWED_STATUSES.has(statusFilter)) {
            return res.status(400).json({ error: 'Invalid status filter' });
        }

        let query;
        const params = [];

        if (req.user.role === 'resident') {
            query = `SELECT ${RESIDENT_COLUMNS} FROM "documentRequests" WHERE "userId" = $1`;
            params.push(req.user.id);
            if (statusFilter) {
                query += ' AND status = $2';
                params.push(statusFilter);
            }
            query += ' ORDER BY "createdAt" DESC';
        } else {
            query = STAFF_JOIN_SELECT;
            if (statusFilter) {
                query += ' WHERE d.status = $1';
                params.push(statusFilter);
            }
            query += ' ORDER BY d."createdAt" DESC';
        }

        const result = await db.query(query, params);
        return res.json(result.rows);
    } catch (err) {
        console.error('Error fetching document requests:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

// POST /api/document-requests/walk-in (Staff/Admin — clearance exempted)
router.post('/walk-in', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    try {
        const body = req.body || {};
        const userId = typeof body.userId === 'string' ? body.userId.trim() : '';
        const documentType = typeof body.documentType === 'string' ? body.documentType.trim() : '';
        const cleanPurpose = typeof body.purpose === 'string' ? body.purpose.trim() : '';
        const method = typeof body.deliveryMethod === 'string' && body.deliveryMethod.trim()
            ? body.deliveryMethod.trim().toLowerCase()
            : 'pickup';
        const cleanBusinessName = typeof body.businessName === 'string' ? body.businessName.trim() : '';
        const cleanBusinessAddress = typeof body.businessAddress === 'string' ? body.businessAddress.trim() : '';
        const cleanBusinessType = typeof body.businessType === 'string' ? body.businessType.trim() : '';
        const rawPaymentMethod = typeof body.paymentMethod === 'string' && body.paymentMethod.trim()
            ? body.paymentMethod.trim().toLowerCase()
            : null;
        const cleanPaymentOr = typeof body.paymentOrNumber === 'string' && body.paymentOrNumber.trim()
            ? body.paymentOrNumber.trim()
            : null;
        const cleanStaffNotes = typeof body.staffNotes === 'string' && body.staffNotes.trim()
            ? body.staffNotes.trim()
            : null;

        if (!isValidUuid(userId)) {
            return res.status(400).json({ error: 'Valid resident userId is required' });
        }
        if (!documentType || !Object.prototype.hasOwnProperty.call(fees, documentType)) {
            return res.status(400).json({ error: 'Valid documentType is required' });
        }
        if (!cleanPurpose) {
            return res.status(400).json({ error: 'Purpose is required' });
        }
        if (!ALLOWED_DELIVERY_METHODS.has(method)) {
            return res.status(400).json({ error: 'deliveryMethod must be pickup, email, or both' });
        }
        if (documentType === 'Business Clearance') {
            if (!cleanBusinessName || !cleanBusinessAddress || !cleanBusinessType) {
                return res.status(400).json({
                    error: 'businessName, businessAddress, and businessType are required for Business Clearance'
                });
            }
        }
        if (rawPaymentMethod && !ALLOWED_PAYMENT_METHODS.has(rawPaymentMethod)) {
            return res.status(400).json({
                error: 'paymentMethod must be one of: cash, debit_card, credit_card, waived, demo'
            });
        }

        const residentRes = await db.query(
            'SELECT id, "fullName", email, purok, "isActive" FROM profiles WHERE id = $1',
            [userId]
        );
        if (residentRes.rows.length === 0) {
            return res.status(404).json({ error: 'Resident not found' });
        }
        if (!residentRes.rows[0].isActive) {
            return res.status(400).json({ error: 'Cannot create walk-in request for an inactive resident account' });
        }

        const fee = fees[documentType];
        const paymentConfirmed = Boolean(rawPaymentMethod || cleanPaymentOr);
        const paymentStatus = paymentConfirmed ? 'confirmed' : 'pending';

        let inserted = null;
        for (let attempt = 0; attempt < 3; attempt++) {
            const controlNumber = generateControlNumber(documentType);
            try {
                const result = await db.query(
                    `INSERT INTO "documentRequests" (
                        "userId", "documentType", "controlNumber", purpose, "deliveryMethod",
                        fee, status, "paymentStatus", "paymentMethod", "paymentOrNumber", "staffNotes",
                        "businessName", "businessAddress", "businessType",
                        "isWalkIn", "purokClearanceUrl", "purokClearanceVerified",
                        "purokClearanceVerifiedBy", "purokClearanceVerifiedAt", "processedBy"
                     ) VALUES (
                        $1, $2, $3, $4, $5,
                        $6, 'pending', $7, $8, $9, $10,
                        $11, $12, $13,
                        true, null, true,
                        $14, now(), $14
                     )
                     RETURNING *`,
                    [
                        userId,
                        documentType,
                        controlNumber,
                        cleanPurpose,
                        method,
                        fee,
                        paymentStatus,
                        rawPaymentMethod,
                        cleanPaymentOr,
                        cleanStaffNotes,
                        documentType === 'Business Clearance' ? cleanBusinessName : null,
                        documentType === 'Business Clearance' ? cleanBusinessAddress : null,
                        documentType === 'Business Clearance' ? cleanBusinessType : null,
                        req.user.id
                    ]
                );
                inserted = result.rows[0];
                break;
            } catch (insertErr) {
                if (insertErr.code === '23505' && attempt < 2) {
                    continue;
                }
                throw insertErr;
            }
        }

        await writeAuditLog(
            req,
            'CLEARANCE_EXEMPTED_WALKIN',
            inserted.requestId,
            `Created walk-in ${documentType} (${inserted.controlNumber}) for ${residentRes.rows[0].fullName}; Purok Clearance exempted`,
            {
                controlNumber: inserted.controlNumber,
                documentType,
                userId,
                paymentStatus
            }
        );

        if (paymentConfirmed) {
            await writeAuditLog(
                req,
                'PAYMENT_CONFIRMED',
                inserted.requestId,
                `Confirmed walk-in payment (${rawPaymentMethod || 'counter'}) OR #${cleanPaymentOr || 'N/A'}`,
                { paymentMethod: rawPaymentMethod, paymentOrNumber: cleanPaymentOr }
            );
        }

        const fullRecord = await fetchStaffDocumentById(inserted.requestId);
        return res.status(201).json(fullRecord || inserted);
    } catch (err) {
        console.error('Error creating walk-in document request:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.get('/:id', authenticateToken, async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid document request ID' });
        }

        if (req.user.role === 'resident') {
            const result = await db.query(
                `SELECT ${RESIDENT_COLUMNS} FROM "documentRequests" WHERE "requestId" = $1`,
                [req.params.id]
            );
            if (result.rows.length === 0) {
                return res.status(404).json({ error: 'Document request not found' });
            }
            const record = result.rows[0];
            if (record.userId !== req.user.id) {
                return res.status(403).json({ error: 'Access denied' });
            }
            return res.json(record);
        }

        const staffRecord = await fetchStaffDocumentById(req.params.id);
        if (!staffRecord) {
            return res.status(404).json({ error: 'Document request not found' });
        }
        return res.json(staffRecord);
    } catch (err) {
        console.error('Error fetching document request detail:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.get('/:id/certificate', authenticateToken, async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid document request ID' });
        }
        const result = await db.query(
            'SELECT "userId", status, "certificateUrl" FROM "documentRequests" WHERE "requestId" = $1',
            [req.params.id]
        );
        if (result.rows.length === 0) {
            return res.status(404).json({ error: 'Document request not found' });
        }

        const record = result.rows[0];
        if (req.user.role === 'resident' && record.userId !== req.user.id) {
            return res.status(403).json({ error: 'Access denied' });
        }

        if ((record.status !== 'ready' && record.status !== 'completed') || !record.certificateUrl) {
            return res.status(404).json({ error: 'Certificate PDF is not available yet' });
        }

        const safeFile = path.basename(record.certificateUrl);
        const certPath = path.resolve(UPLOADS_ROOT, 'certificates', safeFile);
        const certRoot = path.resolve(UPLOADS_ROOT, 'certificates');
        if (!certPath.startsWith(certRoot + path.sep) || !fs.existsSync(certPath)) {
            return res.status(404).json({ error: 'Generated certificate file not found on server' });
        }

        res.setHeader('Content-Type', 'application/pdf');
        return res.sendFile(certPath);
    } catch (err) {
        console.error('Error downloading certificate:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.post('/', authenticateToken, requireRole('resident'), uploadClearance, async (req, res) => {
    try {
        const body = req.body || {};
        const {
            documentType,
            purpose,
            deliveryMethod,
            businessName,
            businessAddress,
            businessType
        } = body;

        if (!documentType || !Object.prototype.hasOwnProperty.call(fees, documentType)) {
            unlinkFilesSafe(req);
            return res.status(400).json({ error: 'Valid documentType is required' });
        }

        const cleanPurpose = typeof purpose === 'string' ? purpose.trim() : '';
        if (!cleanPurpose) {
            unlinkFilesSafe(req);
            return res.status(400).json({ error: 'Purpose is required' });
        }

        const method = typeof deliveryMethod === 'string' && deliveryMethod.trim()
            ? deliveryMethod.trim().toLowerCase()
            : 'pickup';
        if (!ALLOWED_DELIVERY_METHODS.has(method)) {
            unlinkFilesSafe(req);
            return res.status(400).json({ error: 'deliveryMethod must be pickup, email, or both' });
        }

        const cleanBusinessName = typeof businessName === 'string' ? businessName.trim() : '';
        const cleanBusinessAddress = typeof businessAddress === 'string' ? businessAddress.trim() : '';
        const cleanBusinessType = typeof businessType === 'string' ? businessType.trim() : '';

        if (documentType === 'Business Clearance') {
            if (!cleanBusinessName || !cleanBusinessAddress || !cleanBusinessType) {
                unlinkFilesSafe(req);
                return res.status(400).json({
                    error: 'businessName, businessAddress, and businessType are required for Business Clearance'
                });
            }
        }

        if (!req.file) {
            return res.status(400).json({
                error: 'Purok Clearance photo is required for online document requests'
            });
        }

        const fee = fees[documentType];
        const clearanceUrl = getUploadRelativePath('clearances', req.file.filename);

        let inserted = null;
        for (let attempt = 0; attempt < 3; attempt++) {
            const controlNumber = generateControlNumber(documentType);
            try {
                const result = await db.query(
                    `INSERT INTO "documentRequests" (
                        "userId", "documentType", "controlNumber", purpose, "deliveryMethod",
                        fee, "businessName", "businessAddress", "businessType",
                        "isWalkIn", "purokClearanceUrl", "purokClearanceVerified"
                     ) VALUES (
                        $1, $2, $3, $4, $5,
                        $6, $7, $8, $9,
                        false, $10, false
                     )
                     RETURNING ${RESIDENT_COLUMNS}`,
                    [
                        req.user.id,
                        documentType,
                        controlNumber,
                        cleanPurpose,
                        method,
                        fee,
                        documentType === 'Business Clearance' ? cleanBusinessName : null,
                        documentType === 'Business Clearance' ? cleanBusinessAddress : null,
                        documentType === 'Business Clearance' ? cleanBusinessType : null,
                        clearanceUrl
                    ]
                );
                inserted = result.rows[0];
                break;
            } catch (insertErr) {
                if (insertErr.code === '23505' && attempt < 2) {
                    continue;
                }
                throw insertErr;
            }
        }

        return res.status(201).json(inserted);
    } catch (err) {
        unlinkFilesSafe(req);
        console.error('Error creating document request:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

// PATCH /api/document-requests/:id/verify-clearance (Staff/Admin)
router.patch('/:id/verify-clearance', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid document request ID' });
        }

        const body = req.body || {};
        if (typeof body.verified !== 'boolean') {
            return res.status(400).json({ error: 'Boolean verified field is required' });
        }
        const verified = body.verified;
        const rejectionReason = typeof body.rejectionReason === 'string' && body.rejectionReason.trim()
            ? body.rejectionReason.trim()
            : null;

        const existingRes = await db.query(
            `SELECT d.*, p.email AS "residentEmail", p."fullName" AS "residentName"
             FROM "documentRequests" d
             JOIN profiles p ON p.id = d."userId"
             WHERE d."requestId" = $1`,
            [req.params.id]
        );
        if (existingRes.rows.length === 0) {
            return res.status(404).json({ error: 'Document request not found' });
        }

        const current = existingRes.rows[0];
        if (current.isWalkIn) {
            return res.status(400).json({ error: 'Walk-in requests are already exempt from Purok Clearance verification' });
        }

        await db.query(
            `UPDATE "documentRequests"
             SET "purokClearanceVerified" = $1,
                 "purokClearanceVerifiedBy" = $2,
                 "purokClearanceVerifiedAt" = now(),
                 "rejectionReason" = CASE WHEN $1 = false AND $3::text IS NOT NULL THEN $3::text ELSE "rejectionReason" END,
                 "processedBy" = $2
             WHERE "requestId" = $4`,
            [verified, req.user.id, rejectionReason, req.params.id]
        );

        await writeAuditLog(
            req,
            verified ? 'CLEARANCE_VERIFIED' : 'CLEARANCE_REJECTED',
            req.params.id,
            verified
                ? `Verified Purok Clearance for ${current.controlNumber}`
                : `Rejected Purok Clearance for ${current.controlNumber}${rejectionReason ? `: ${rejectionReason}` : ''}`,
            { verified, rejectionReason, controlNumber: current.controlNumber }
        );

        const title = verified
            ? 'Purok Clearance Verified'
            : 'Purok Clearance Needs Re-Upload';
        const message = verified
            ? `Your Purok Clearance for ${current.documentType} (${current.controlNumber}) has been verified by barangay staff.`
            : `Your Purok Clearance for ${current.documentType} (${current.controlNumber}) was not accepted${rejectionReason ? `: ${rejectionReason}` : ''}. Please submit a clearer Purok Clearance.`;

        notificationService.notifyUser({
            userId: current.userId,
            email: current.residentEmail,
            title,
            message,
            type: 'request_update',
            relatedId: current.requestId,
            sendEmailFlag: !verified
        }).catch((notifyErr) => {
            console.error('Clearance verification notification error:', notifyErr);
        });

        const updated = await fetchStaffDocumentById(req.params.id);
        return res.json(updated);
    } catch (err) {
        console.error('Error verifying clearance:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

// PATCH /api/document-requests/:id (Staff/Admin — status progression, payment recording, staff notes, PDF generation)
router.patch('/:id', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid document request ID' });
        }

        const body = req.body || {};
        const rawStatus = typeof body.status === 'string' && body.status.trim()
            ? body.status.trim().toLowerCase()
            : null;
        const rawPaymentStatus = typeof body.paymentStatus === 'string' && body.paymentStatus.trim()
            ? body.paymentStatus.trim().toLowerCase()
            : null;
        const rawPaymentMethod = typeof body.paymentMethod === 'string' && body.paymentMethod.trim()
            ? body.paymentMethod.trim().toLowerCase()
            : null;
        const cleanPaymentOr = typeof body.paymentOrNumber === 'string' && body.paymentOrNumber.trim()
            ? body.paymentOrNumber.trim()
            : null;
        const cleanRejectionReason = typeof body.rejectionReason === 'string' && body.rejectionReason.trim()
            ? body.rejectionReason.trim()
            : null;
        const hasStaffNotes = Object.prototype.hasOwnProperty.call(body, 'staffNotes');
        const cleanStaffNotes = hasStaffNotes
            ? (typeof body.staffNotes === 'string' ? body.staffNotes.trim() : null)
            : undefined;

        if (rawStatus && !ALLOWED_STATUSES.has(rawStatus)) {
            return res.status(400).json({ error: 'Invalid status value' });
        }
        if (rawPaymentStatus && rawPaymentStatus !== 'pending' && rawPaymentStatus !== 'confirmed') {
            return res.status(400).json({ error: 'paymentStatus must be pending or confirmed' });
        }
        if (rawPaymentMethod && !ALLOWED_PAYMENT_METHODS.has(rawPaymentMethod)) {
            return res.status(400).json({
                error: 'paymentMethod must be one of: cash, debit_card, credit_card, waived, demo'
            });
        }

        const existingRes = await db.query(
            `SELECT d.*,
                    p."fullName" AS "residentName",
                    p.email AS "residentEmail",
                    p.purok AS "residentPurok",
                    p.address AS "residentAddress",
                    p."civilStatus" AS "residentCivilStatus",
                    p.citizenship AS "residentCitizenship"
             FROM "documentRequests" d
             JOIN profiles p ON p.id = d."userId"
             WHERE d."requestId" = $1`,
            [req.params.id]
        );
        if (existingRes.rows.length === 0) {
            return res.status(404).json({ error: 'Document request not found' });
        }

        const current = existingRes.rows[0];
        const nextStatus = rawStatus || current.status;
        const statusChanged = rawStatus !== null && rawStatus !== current.status;

        // Enforce lifecycle transitions
        if (statusChanged) {
            const allowedNext = ALLOWED_TRANSITIONS[current.status] || new Set();
            if (!allowedNext.has(nextStatus)) {
                return res.status(400).json({
                    error: `Cannot transition request from '${current.status}' to '${nextStatus}'`
                });
            }

            // Hard business rule: online requests cannot move past pending until Purok Clearance is verified
            if (
                current.status === 'pending' &&
                nextStatus !== 'rejected' &&
                !current.isWalkIn &&
                !current.purokClearanceVerified
            ) {
                return res.status(400).json({
                    error: 'Online document requests require Purok Clearance verification before moving past pending'
                });
            }

            if (nextStatus === 'rejected' && !cleanRejectionReason) {
                return res.status(400).json({
                    error: 'rejectionReason is required when rejecting a document request'
                });
            }
        }

        const recordingPayment = Boolean(
            rawPaymentMethod || cleanPaymentOr || rawPaymentStatus === 'confirmed'
        );
        const nextPaymentStatus = recordingPayment
            ? 'confirmed'
            : (rawPaymentStatus || current.paymentStatus);
        const nextPaymentMethod = rawPaymentMethod || current.paymentMethod;
        const nextPaymentOr = cleanPaymentOr || current.paymentOrNumber;
        const nextRejectionReason = cleanRejectionReason || current.rejectionReason;
        const nextStaffNotes = hasStaffNotes ? cleanStaffNotes : current.staffNotes;

        let nextCertificateUrl = current.certificateUrl;
        let generatedPdfAbsolutePath = null;

        // Generate PDF certificate when transitioning to ready (or if ready without a PDF yet)
        if (nextStatus === 'ready' && (statusChanged || !current.certificateUrl)) {
            const pdfResult = await certificateService.generateCertificatePdf({
                request: {
                    ...current,
                    status: nextStatus,
                    paymentStatus: nextPaymentStatus,
                    paymentMethod: nextPaymentMethod,
                    paymentOrNumber: nextPaymentOr
                },
                resident: {
                    fullName: current.residentName,
                    purok: current.residentPurok,
                    address: current.residentAddress,
                    civilStatus: current.residentCivilStatus,
                    citizenship: current.residentCitizenship
                }
            });
            nextCertificateUrl = pdfResult.relativePath;
            generatedPdfAbsolutePath = pdfResult.absolutePath;
        }

        await db.query(
            `UPDATE "documentRequests"
             SET status = $1,
                 "paymentStatus" = $2,
                 "paymentMethod" = $3,
                 "paymentOrNumber" = $4,
                 "rejectionReason" = $5,
                 "staffNotes" = $6,
                 "certificateUrl" = $7,
                 "processedBy" = $8,
                 "completedAt" = CASE WHEN $1 = 'completed' AND "completedAt" IS NULL THEN now() ELSE "completedAt" END
             WHERE "requestId" = $9`,
            [
                nextStatus,
                nextPaymentStatus,
                nextPaymentMethod,
                nextPaymentOr,
                nextRejectionReason,
                nextStaffNotes,
                nextCertificateUrl,
                req.user.id,
                req.params.id
            ]
        );

        // Audit logging
        if (statusChanged) {
            await writeAuditLog(
                req,
                'STATUS_CHANGE',
                req.params.id,
                `Changed ${current.documentType} (${current.controlNumber}) status from ${current.status} to ${nextStatus}`,
                {
                    previousStatus: current.status,
                    newStatus: nextStatus,
                    rejectionReason: nextStatus === 'rejected' ? nextRejectionReason : null
                }
            );
        }

        if (recordingPayment && (current.paymentStatus !== 'confirmed' || rawPaymentMethod || cleanPaymentOr)) {
            await writeAuditLog(
                req,
                'PAYMENT_CONFIRMED',
                req.params.id,
                `Recorded payment for ${current.controlNumber} (${nextPaymentMethod || 'recorded'}, OR #${nextPaymentOr || 'N/A'})`,
                {
                    paymentMethod: nextPaymentMethod,
                    paymentOrNumber: nextPaymentOr,
                    paymentStatus: nextPaymentStatus
                }
            );
        }

        // Resident notifications on status change
        if (statusChanged) {
            let title = `Request Update: ${current.documentType}`;
            let message = `Your ${current.documentType} request (${current.controlNumber}) is now ${nextStatus}.`;
            let sendEmailFlag = false;
            let attachments = null;

            if (nextStatus === 'ready') {
                const delivery = (current.deliveryMethod || 'pickup').toLowerCase();
                sendEmailFlag = true;
                title = `${current.documentType} Ready`;
                if (delivery === 'email' || delivery === 'both') {
                    message = `Your ${current.documentType} (${current.controlNumber}) is ready. Your official PDF certificate is attached and available for download in BDMS Mobile.`;
                    const pdfPath = generatedPdfAbsolutePath || (nextCertificateUrl
                        ? path.resolve(UPLOADS_ROOT, 'certificates', path.basename(nextCertificateUrl))
                        : null);
                    if (pdfPath && fs.existsSync(pdfPath)) {
                        attachments = [{
                            filename: `${current.controlNumber || 'certificate'}.pdf`,
                            content: fs.readFileSync(pdfPath)
                        }];
                    }
                } else {
                    message = `Your ${current.documentType} (${current.controlNumber}) is ready for pickup at the Barangay Hall.`;
                }
            } else if (nextStatus === 'completed') {
                sendEmailFlag = true;
                title = `${current.documentType} Completed`;
                message = `Your ${current.documentType} request (${current.controlNumber}) has been marked completed.`;
            } else if (nextStatus === 'rejected') {
                sendEmailFlag = true;
                title = `${current.documentType} Rejected`;
                message = `Your ${current.documentType} request (${current.controlNumber}) was rejected. Reason: ${nextRejectionReason}`;
            }

            notificationService.notifyUser({
                userId: current.userId,
                email: current.residentEmail,
                title,
                message,
                type: 'request_update',
                relatedId: current.requestId,
                sendEmailFlag,
                attachments
            }).catch((notifyErr) => {
                console.error('Document status notification error:', notifyErr);
            });
        }

        const updated = await fetchStaffDocumentById(req.params.id);
        return res.json(updated);
    } catch (err) {
        console.error('Error updating document request:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

module.exports = router;
module.exports.listDocumentTypes = listDocumentTypes;

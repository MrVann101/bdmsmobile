const express = require('express');
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { complaintRateLimit } = require('../middleware/rateLimitMiddleware');
const { uploadComplaintPhotos, getUploadRelativePath } = require('../middleware/uploadMiddleware');
const { writeAuditLog } = require('../services/auditLogService');
const notificationService = require('../services/notificationService');
const { isValidUuid, unlinkFilesSafe } = require('../utils/validators');

const router = express.Router();

const ALLOWED_CATEGORIES = new Set(['noise', 'sanitation', 'dispute', 'infrastructure', 'other']);
const ALLOWED_RESOLVE_STATUSES = new Set(['reviewing', 'resolved', 'dismissed']);

function computeSlaHours(category) {
    return category === 'infrastructure' ? 72 : 48;
}

router.get('/', authenticateToken, async (req, res) => {
    try {
        let query;
        const params = [];

        if (req.user.role === 'resident') {
            query = 'SELECT * FROM complaints WHERE "userId" = $1 ORDER BY "createdAt" DESC';
            params.push(req.user.id);
        } else {
            // Staff/Admin: sorted server-side by high priority first, then earliest SLA due date
            // Joins only safe resident display fields
            query = `
                SELECT c.*,
                       p."fullName" AS "residentName",
                       p."mobileNumber" AS "residentMobile"
                FROM complaints c
                JOIN profiles p ON p.id = c."userId"
                ORDER BY (c.priority = 'high') DESC, c."slaDueAt" ASC
            `;
        }

        const result = await db.query(query, params);
        return res.json(result.rows);
    } catch (err) {
        console.error('Error fetching complaints:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.get('/:id', authenticateToken, async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid complaint ID' });
        }
        const query = req.user.role === 'resident'
            ? 'SELECT * FROM complaints WHERE "complaintId" = $1'
            : `SELECT c.*, p."fullName" AS "residentName", p."mobileNumber" AS "residentMobile"
               FROM complaints c
               JOIN profiles p ON p.id = c."userId"
               WHERE c."complaintId" = $1`;
        const result = await db.query(query, [req.params.id]);
        if (result.rows.length === 0) {
            return res.status(404).json({ error: 'Complaint not found' });
        }
        const record = result.rows[0];
        if (req.user.role === 'resident' && record.userId !== req.user.id) {
            return res.status(403).json({ error: 'Access denied' });
        }
        return res.json(record);
    } catch (err) {
        console.error('Error fetching complaint detail:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.post('/', authenticateToken, requireRole('resident'), complaintRateLimit, uploadComplaintPhotos, async (req, res) => {
    try {
        const body = req.body || {};
        const rawCategory = typeof body.category === 'string' ? body.category.trim().toLowerCase() : '';
        const cleanDescription = typeof body.description === 'string' ? body.description.trim() : '';

        if (!ALLOWED_CATEGORIES.has(rawCategory)) {
            unlinkFilesSafe(req);
            return res.status(400).json({
                error: 'Category must be one of: noise, sanitation, dispute, infrastructure, other'
            });
        }
        if (!cleanDescription) {
            unlinkFilesSafe(req);
            return res.status(400).json({ error: 'Description is required' });
        }

        const slaHours = computeSlaHours(rawCategory);
        const slaDueAt = new Date(Date.now() + slaHours * 60 * 60 * 1000);
        const photoUrls = Array.isArray(req.files) && req.files.length > 0
            ? req.files.map((f) => getUploadRelativePath('complaints', f.filename))
            : null;

        const result = await db.query(
            `INSERT INTO complaints ("userId", purok, category, description, "photoUrls", "slaDueAt")
             VALUES ($1, $2, $3, $4, $5, $6)
             RETURNING *`,
            [req.user.id, req.user.purok, rawCategory, cleanDescription, photoUrls, slaDueAt]
        );

        return res.status(201).json(result.rows[0]);
    } catch (err) {
        unlinkFilesSafe(req);
        console.error('Error creating complaint:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.patch('/:id/resolve', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid complaint ID' });
        }

        const body = req.body || {};
        const nextStatus = typeof body.status === 'string' && body.status.trim()
            ? body.status.trim().toLowerCase()
            : 'resolved';
        const cleanResponse = typeof body.staffResponse === 'string'
            ? body.staffResponse.trim()
            : '';

        if (!ALLOWED_RESOLVE_STATUSES.has(nextStatus)) {
            return res.status(400).json({
                error: 'Status must be one of: reviewing, resolved, dismissed'
            });
        }

        if ((nextStatus === 'resolved' || nextStatus === 'dismissed') && !cleanResponse) {
            return res.status(400).json({
                error: 'staffResponse is required when resolving or dismissing a complaint'
            });
        }

        const result = await db.query(
            `UPDATE complaints
             SET status = $1,
                 "staffResponse" = CASE WHEN $2 <> '' THEN $2 ELSE "staffResponse" END,
                 "handledBy" = $3,
                 "resolvedAt" = CASE WHEN $1 IN ('resolved', 'dismissed') THEN now() ELSE "resolvedAt" END
             WHERE "complaintId" = $4
             RETURNING *`,
            [nextStatus, cleanResponse, req.user.id, req.params.id]
        );
        if (result.rows.length === 0) {
            return res.status(404).json({ error: 'Complaint not found' });
        }

        const updated = result.rows[0];
        const residentRes = await db.query(
            'SELECT id, email, "fullName", "mobileNumber" FROM profiles WHERE id = $1',
            [updated.userId]
        );
        const resident = residentRes.rows[0] || null;

        const auditAction = nextStatus === 'dismissed'
            ? 'COMPLAINT_DISMISSED'
            : (nextStatus === 'reviewing' ? 'COMPLAINT_REVIEWING' : 'COMPLAINT_RESOLVED');

        await writeAuditLog(
            req,
            auditAction,
            updated.complaintId,
            `Marked ${updated.category} complaint as ${nextStatus}`,
            { status: nextStatus, purok: updated.purok }
        );

        if (resident) {
            const title = nextStatus === 'reviewing'
                ? 'Complaint Under Review'
                : (nextStatus === 'dismissed' ? 'Complaint Dismissed' : 'Complaint Resolved');
            const message = nextStatus === 'reviewing'
                ? `Your ${updated.category} complaint is now being reviewed by barangay staff.`
                : `Your ${updated.category} complaint has been ${nextStatus}. Staff response: ${updated.staffResponse}`;

            notificationService.notifyUser({
                userId: resident.id,
                email: resident.email,
                title,
                message,
                type: 'complaint',
                relatedId: updated.complaintId,
                sendEmailFlag: nextStatus === 'resolved' || nextStatus === 'dismissed'
            }).catch((notifyErr) => {
                console.error('Complaint resolution notification error:', notifyErr);
            });
        }

        return res.json({
            ...updated,
            residentName: resident ? resident.fullName : null,
            residentMobile: resident ? resident.mobileNumber : null
        });
    } catch (err) {
        console.error('Error resolving complaint:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

module.exports = router;

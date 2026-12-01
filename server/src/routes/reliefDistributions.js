const express = require('express');
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { writeAuditLog } = require('../services/auditLogService');
const notificationService = require('../services/notificationService');
const { isValidUuid } = require('../utils/validators');

const router = express.Router();

// GET /api/relief-distributions?reportId=
router.get('/', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    try {
        const reportId = typeof req.query.reportId === 'string' ? req.query.reportId.trim() : '';
        if (!reportId || !isValidUuid(reportId)) {
            return res.status(400).json({ error: 'A valid reportId query parameter is required' });
        }

        const result = await db.query(
            `SELECT rd.*,
                    p."fullName" AS "residentName",
                    p."mobileNumber" AS "residentMobile"
             FROM "reliefDistributions" rd
             JOIN profiles p ON p.id = rd."residentId"
             WHERE rd."reportId" = $1
             ORDER BY rd."createdAt" DESC`,
            [reportId]
        );

        return res.json(result.rows);
    } catch (err) {
        console.error('Error fetching relief distributions:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

// POST /api/relief-distributions
// Executes the flagship transaction: duplicate check -> insert -> update emergency report -> audit log -> notification
router.post('/', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    const body = req.body || {};
    const reportId = typeof body.reportId === 'string' ? body.reportId.trim() : '';
    const residentId = typeof body.residentId === 'string' ? body.residentId.trim() : '';
    const itemsGiven = typeof body.itemsGiven === 'string' ? body.itemsGiven.trim() : '';
    const markResolved = body.markResolved === true;

    if (!isValidUuid(reportId)) {
        return res.status(400).json({ error: 'Valid reportId is required' });
    }
    if (!isValidUuid(residentId)) {
        return res.status(400).json({ error: 'Valid residentId is required' });
    }
    if (!itemsGiven) {
        return res.status(400).json({ error: 'itemsGiven is required' });
    }

    const client = await db.pool.connect();
    let committedDistribution = null;
    let notificationRecord = null;
    let residentInfo = null;
    let reportInfo = null;

    try {
        await client.query('BEGIN');

        // 1. Verify report exists and is verified (or already relief_dispatched for additional residents)
        const reportRes = await client.query(
            'SELECT * FROM "emergencyReports" WHERE "reportId" = $1 FOR UPDATE',
            [reportId]
        );
        if (reportRes.rows.length === 0) {
            await client.query('ROLLBACK');
            return res.status(404).json({ error: 'Emergency report not found' });
        }
        reportInfo = reportRes.rows[0];
        if (reportInfo.status !== 'verified' && reportInfo.status !== 'relief_dispatched') {
            await client.query('ROLLBACK');
            return res.status(400).json({
                error: 'Emergency report must be verified before relief can be dispatched'
            });
        }

        // Verify resident exists
        const residentRes = await client.query(
            'SELECT id, "fullName", email, purok, "isActive" FROM profiles WHERE id = $1',
            [residentId]
        );
        if (residentRes.rows.length === 0) {
            await client.query('ROLLBACK');
            return res.status(404).json({ error: 'Resident not found' });
        }
        residentInfo = residentRes.rows[0];

        // 2. Application-level duplicate check (backed by UNIQUE ("reportId", "residentId"))
        const existingRes = await client.query(
            'SELECT "distributionId" FROM "reliefDistributions" WHERE "reportId" = $1 AND "residentId" = $2',
            [reportId, residentId]
        );
        if (existingRes.rows.length > 0) {
            await client.query('ROLLBACK');
            return res.status(409).json({
                error: 'Relief has already been dispatched to this resident for this emergency report'
            });
        }

        // 3. Insert into reliefDistributions
        const insertRes = await client.query(
            `INSERT INTO "reliefDistributions" ("reportId", "residentId", purok, "itemsGiven", "distributedBy")
             VALUES ($1, $2, $3, $4, $5)
             RETURNING *`,
            [reportId, residentId, reportInfo.purok, itemsGiven, req.user.id]
        );
        committedDistribution = insertRes.rows[0];

        // 4. Update emergencyReports status
        const nextStatus = markResolved ? 'resolved' : 'relief_dispatched';
        await client.query(
            'UPDATE "emergencyReports" SET status = $1 WHERE "reportId" = $2',
            [nextStatus, reportId]
        );

        // 5. Insert immutable auditLogs row inside the same transaction
        await writeAuditLog(
            req,
            'RELIEF_DISPATCHED',
            committedDistribution.distributionId,
            `Dispatched relief (${itemsGiven}) to ${residentInfo.fullName} in ${reportInfo.purok}`,
            {
                reportId,
                residentId,
                purok: reportInfo.purok,
                itemsGiven,
                reportStatus: nextStatus
            },
            client
        );

        // 6. Insert notifications row inside the same transaction
        const title = 'Relief Goods Dispatched';
        const message = `Relief goods (${itemsGiven}) have been recorded for your household in ${reportInfo.purok} for the ${reportInfo.disasterType} response.`;
        notificationRecord = await notificationService.pushInApp({
            userId: residentInfo.id,
            title,
            message,
            type: 'emergency',
            relatedId: reportId,
            deliveryStatus: residentInfo.email ? 'pending' : 'sent',
            client
        });

        await client.query('COMMIT');
    } catch (err) {
        try {
            await client.query('ROLLBACK');
        } catch (_rbErr) {
            // Ignore rollback errors
        }
        if (err && err.code === '23505') {
            return res.status(409).json({
                error: 'Relief has already been dispatched to this resident for this emergency report'
            });
        }
        console.error('Error dispatching relief:', err);
        return res.status(500).json({ error: 'Server error' });
    } finally {
        client.release();
    }

    // Send Resend email notification after transaction commits
    if (residentInfo && residentInfo.email && notificationRecord) {
        notificationService.sendNotificationEmail({
            notificationId: notificationRecord.notificationId,
            toEmail: residentInfo.email,
            subject: notificationRecord.title,
            text: notificationRecord.message,
            html: `<p>${notificationRecord.message}</p>`
        }).catch((emailErr) => {
            console.error('Post-commit relief email error:', emailErr);
        });
    }

    return res.status(201).json({
        ...committedDistribution,
        residentName: residentInfo ? residentInfo.fullName : null
    });
});

module.exports = router;

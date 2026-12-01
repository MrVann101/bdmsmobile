const express = require('express');
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const notificationService = require('../services/notificationService');
const { writeAuditLog } = require('../services/auditLogService');
const { isValidUuid } = require('../utils/validators');

const router = express.Router();

const ALLOWED_DELIVERY_STATUSES = new Set(['pending', 'sent', 'failed', 'cancelled']);

async function fetchNotificationWithRecipient(notificationId) {
    const result = await db.query(
        `SELECT n."notificationId",
                n."userId",
                p."fullName" AS "recipientName",
                p.email AS "recipientEmail",
                n.title,
                n.message,
                n.type,
                n."isRead",
                n."relatedId",
                n."deliveryStatus",
                n."deliveryAttempts",
                n."lastAttemptAt",
                n."failureReason",
                n."createdAt"
         FROM notifications n
         LEFT JOIN profiles p ON p.id = n."userId"
         WHERE n."notificationId" = $1`,
        [notificationId]
    );
    return result.rows[0] || null;
}

router.get('/me', authenticateToken, async (req, res) => {
    try {
        const result = await db.query(
            'SELECT * FROM notifications WHERE "userId" = $1 ORDER BY "createdAt" DESC',
            [req.user.id]
        );
        return res.json(result.rows);
    } catch (err) {
        console.error('Error fetching notifications:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.patch('/:id/read', authenticateToken, async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid notification ID' });
        }
        const result = await db.query(
            `UPDATE notifications
             SET "isRead" = TRUE
             WHERE "notificationId" = $1 AND "userId" = $2
             RETURNING *`,
            [req.params.id, req.user.id]
        );
        if (result.rows.length === 0) {
            return res.status(404).json({ error: 'Notification not found' });
        }
        return res.json(result.rows[0]);
    } catch (err) {
        console.error('Error marking notification read:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

// Admin Notification Center (S11)
router.get('/', authenticateToken, requireRole('admin'), async (req, res) => {
    try {
        const rawStatus = typeof req.query.deliveryStatus === 'string'
            ? req.query.deliveryStatus.trim().toLowerCase()
            : '';

        if (rawStatus && !ALLOWED_DELIVERY_STATUSES.has(rawStatus)) {
            return res.status(400).json({
                error: 'deliveryStatus must be one of: pending, sent, failed, cancelled'
            });
        }

        const params = [];
        let whereSql = '';
        if (rawStatus) {
            params.push(rawStatus);
            whereSql = 'WHERE n."deliveryStatus" = $1';
        }

        const result = await db.query(
            `SELECT n."notificationId",
                    n."userId",
                    p."fullName" AS "recipientName",
                    p.email AS "recipientEmail",
                    n.title,
                    n.message,
                    n.type,
                    n."isRead",
                    n."relatedId",
                    n."deliveryStatus",
                    n."deliveryAttempts",
                    n."lastAttemptAt",
                    n."failureReason",
                    n."createdAt"
             FROM notifications n
             LEFT JOIN profiles p ON p.id = n."userId"
             ${whereSql}
             ORDER BY n."createdAt" DESC`,
            params
        );
        return res.json(result.rows);
    } catch (err) {
        console.error('Error fetching admin notifications:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.post('/:id/retry', authenticateToken, requireRole('admin'), async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid notification ID' });
        }

        const outcome = await notificationService.retryNotificationEmail(req.params.id);
        if (!outcome.found) {
            return res.status(404).json({ error: 'Notification not found' });
        }
        if (outcome.invalidState) {
            return res.status(400).json({ error: outcome.error || 'Only failed notifications can be retried' });
        }

        await writeAuditLog(
            req,
            'NOTIFICATION_RETRIED',
            req.params.id,
            `Retried email delivery for notification ${req.params.id} (${outcome.success ? 'sent' : 'failed'})`,
            {
                success: outcome.success,
                deliveryStatus: outcome.notification ? outcome.notification.deliveryStatus : null,
                failureReason: outcome.error || null
            }
        );

        const enriched = await fetchNotificationWithRecipient(req.params.id);
        return res.json(enriched || outcome.notification);
    } catch (err) {
        console.error('Error retrying notification:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.post('/:id/cancel', authenticateToken, requireRole('admin'), async (req, res) => {
    try {
        if (!isValidUuid(req.params.id)) {
            return res.status(400).json({ error: 'Invalid notification ID' });
        }

        const client = await db.pool.connect();
        try {
            await client.query('BEGIN');
            const outcome = await notificationService.cancelNotification(req.params.id, client);
            if (!outcome.found) {
                await client.query('ROLLBACK');
                return res.status(404).json({ error: 'Notification not found' });
            }
            if (outcome.invalidState) {
                await client.query('ROLLBACK');
                return res.status(400).json({ error: 'Only pending notifications can be cancelled' });
            }

            await writeAuditLog(
                req,
                'NOTIFICATION_CANCELLED',
                req.params.id,
                `Cancelled pending notification ${req.params.id}`,
                { previousStatus: 'pending', newStatus: 'cancelled' },
                client
            );

            await client.query('COMMIT');
        } catch (txErr) {
            try {
                await client.query('ROLLBACK');
            } catch (_rollbackErr) {
                // ignore rollback failure
            }
            throw txErr;
        } finally {
            client.release();
        }

        const enriched = await fetchNotificationWithRecipient(req.params.id);
        return res.json(enriched);
    } catch (err) {
        console.error('Error cancelling notification:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

module.exports = router;

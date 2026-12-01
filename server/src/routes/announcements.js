const express = require('express');
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { writeAuditLog } = require('../services/auditLogService');
const notificationService = require('../services/notificationService');

const router = express.Router();

const ALLOWED_CATEGORIES = new Set(['general', 'event', 'emergency']);

router.get('/', authenticateToken, async (req, res) => {
    try {
        if (req.user.role === 'resident') {
            const result = await db.query(
                `SELECT *
                 FROM announcements
                 WHERE ("expiresAt" IS NULL OR "expiresAt" > now())
                   AND (
                       "targetPurok" IS NULL
                       OR cardinality("targetPurok") = 0
                       OR ($1::text IS NOT NULL AND $1::text = ANY("targetPurok"))
                   )
                 ORDER BY (category = 'emergency') DESC, "createdAt" DESC`,
                [req.user.purok || null]
            );
            return res.json(result.rows);
        }

        const result = await db.query('SELECT * FROM announcements ORDER BY "createdAt" DESC');
        return res.json(result.rows);
    } catch (err) {
        console.error('Error fetching announcements:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.post('/', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    try {
        const body = req.body || {};
        const cleanTitle = typeof body.title === 'string' ? body.title.trim() : '';
        const cleanBody = typeof body.body === 'string' ? body.body.trim() : '';
        const cleanCategory = typeof body.category === 'string' && body.category.trim()
            ? body.category.trim().toLowerCase()
            : 'general';
        const rawExpiresAt = typeof body.expiresAt === 'string' && body.expiresAt.trim()
            ? body.expiresAt.trim()
            : null;

        if (!cleanTitle) {
            return res.status(400).json({ error: 'Announcement title is required' });
        }
        if (!cleanBody) {
            return res.status(400).json({ error: 'Announcement body is required' });
        }
        if (!ALLOWED_CATEGORIES.has(cleanCategory)) {
            return res.status(400).json({ error: 'category must be one of: general, event, emergency' });
        }

        let expiresAtDate = null;
        if (rawExpiresAt) {
            const parsed = new Date(rawExpiresAt);
            if (Number.isNaN(parsed.getTime())) {
                return res.status(400).json({ error: 'expiresAt must be a valid ISO-8601 date/timestamp' });
            }
            expiresAtDate = parsed.toISOString();
        }

        // Validate every element of targetPurok against puroks(name)
        let normalizedTargetPuroks = null;
        if (body.targetPurok !== undefined && body.targetPurok !== null) {
            if (!Array.isArray(body.targetPurok)) {
                return res.status(400).json({ error: 'targetPurok must be an array of Purok names' });
            }
            const cleaned = Array.from(new Set(
                body.targetPurok
                    .map((item) => (typeof item === 'string' ? item.trim() : ''))
                    .filter(Boolean)
            ));

            if (cleaned.length > 0) {
                const validRes = await db.query(
                    'SELECT name FROM puroks WHERE name = ANY($1::text[])',
                    [cleaned]
                );
                const validSet = new Set(validRes.rows.map((r) => r.name));
                const unknown = cleaned.filter((p) => !validSet.has(p));
                if (unknown.length > 0) {
                    return res.status(400).json({
                        error: `Unknown Purok(s): ${unknown.join(', ')}`
                    });
                }
                normalizedTargetPuroks = cleaned;
            }
        }

        const result = await db.query(
            `INSERT INTO announcements (title, body, category, "targetPurok", "postedBy", "expiresAt")
             VALUES ($1, $2, $3, $4, $5, $6)
             RETURNING *`,
            [cleanTitle, cleanBody, cleanCategory, normalizedTargetPuroks, req.user.id, expiresAtDate]
        );
        const created = result.rows[0];

        await writeAuditLog(
            req,
            'ANNOUNCEMENT_PUBLISHED',
            created.announcementId,
            `Published ${cleanCategory} announcement "${cleanTitle}" (${normalizedTargetPuroks ? normalizedTargetPuroks.join(', ') : 'Barangay-Wide'})`,
            { category: cleanCategory, targetPurok: normalizedTargetPuroks }
        );

        // Fan out notifications to targeted active residents via FIFO queue
        let notifiedCount = 0;
        try {
            const fanoutResults = await notificationService.broadcastToPurok({
                purok: normalizedTargetPuroks,
                title: cleanCategory === 'emergency' ? `[EMERGENCY] ${cleanTitle}` : cleanTitle,
                message: cleanBody,
                type: 'announcement',
                relatedId: created.announcementId,
                sendEmailFlag: true
            });
            notifiedCount = fanoutResults.length;
        } catch (fanoutErr) {
            console.error('Announcement fan-out notification error:', fanoutErr);
        }

        return res.status(201).json({
            ...created,
            notifiedCount
        });
    } catch (err) {
        console.error('Error creating announcement:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

module.exports = router;

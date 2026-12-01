const express = require('express');
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { writeAuditLog } = require('../services/auditLogService');

const router = express.Router();

// Add-only resource in v1: NO PUT, PATCH, or DELETE routes exist for puroks.
router.get('/', async (_req, res) => {
    try {
        const result = await db.query('SELECT name, description, "createdAt" FROM puroks ORDER BY name ASC');
        return res.json(result.rows);
    } catch (err) {
        console.error('Error fetching puroks:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.post('/', authenticateToken, requireRole('admin'), async (req, res) => {
    const body = req.body || {};
    const name = typeof body.name === 'string' ? body.name.trim() : '';
    const description = typeof body.description === 'string' && body.description.trim()
        ? body.description.trim()
        : null;

    if (!name) {
        return res.status(400).json({ error: 'Purok name required' });
    }

    const client = await db.pool.connect();
    try {
        await client.query('BEGIN');

        const result = await client.query(
            'INSERT INTO puroks (name, description) VALUES ($1, $2) RETURNING name, description, "createdAt"',
            [name, description]
        );
        const created = result.rows[0];

        await writeAuditLog(
            req,
            'PUROK_ADDED',
            null,
            `Added Purok: ${created.name}`,
            { name: created.name, description: created.description },
            client
        );

        await client.query('COMMIT');
        return res.status(201).json(created);
    } catch (err) {
        try {
            await client.query('ROLLBACK');
        } catch (_rollbackErr) {
            // ignore rollback failure
        }
        if (err && err.code === '23505') {
            return res.status(409).json({ error: 'Purok with this name already exists' });
        }
        console.error('Error creating purok:', err);
        return res.status(500).json({ error: 'Server error' });
    } finally {
        client.release();
    }
});

module.exports = router;

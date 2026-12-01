const express = require('express');
const router = express.Router();
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { writeAuditLog } = require('../services/auditLogService');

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
    try {
        const { name, description } = req.body || {};
        const cleanName = typeof name === 'string' ? name.trim() : '';
        const cleanDescription = typeof description === 'string' && description.trim() ? description.trim() : null;

        if (!cleanName) {
            return res.status(400).json({ error: 'Purok name required' });
        }

        const result = await db.query(
            'INSERT INTO puroks (name, description) VALUES ($1, $2) RETURNING name, description, "createdAt"',
            [cleanName, cleanDescription]
        );
        const created = result.rows[0];

        await writeAuditLog(
            req,
            'PUROK_ADDED',
            null,
            `Added Purok "${created.name}"`,
            { name: created.name, description: created.description }
        );

        return res.status(201).json(created);
    } catch (err) {
        if (err && err.code === '23505') {
            return res.status(409).json({ error: 'Purok already exists' });
        }
        console.error('Error creating purok:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

module.exports = router;

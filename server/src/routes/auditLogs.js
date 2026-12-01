const express = require('express');
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { isValidUuid } = require('../utils/validators');

const router = express.Router();

// Strictly read-only: NO POST, PUT, PATCH, or DELETE routes exist on /api/audit-logs.
router.get('/', authenticateToken, requireRole('admin'), async (req, res) => {
    try {
        const whereClauses = [];
        const params = [];

        const action = typeof req.query.action === 'string' ? req.query.action.trim() : '';
        if (action) {
            params.push(action);
            whereClauses.push(`a.action = $${params.length}`);
        }

        const performedBy = typeof req.query.performedBy === 'string' ? req.query.performedBy.trim() : '';
        if (performedBy) {
            if (!isValidUuid(performedBy)) {
                return res.status(400).json({ error: 'Invalid performedBy user ID' });
            }
            params.push(performedBy);
            whereClauses.push(`a."performedBy" = $${params.length}`);
        }

        const q = typeof req.query.q === 'string' ? req.query.q.trim() : '';
        if (q) {
            params.push(`%${q}%`);
            const pIdx = params.length;
            whereClauses.push(
                `(a.action ILIKE $${pIdx} OR COALESCE(a.details, '') ILIKE $${pIdx} OR p."fullName" ILIKE $${pIdx} OR p.email ILIKE $${pIdx})`
            );
        }

        const rawLimit = Number.parseInt(String(req.query.limit || '100'), 10);
        const limit = Number.isFinite(rawLimit) ? Math.min(Math.max(rawLimit, 1), 200) : 100;
        params.push(limit);

        const whereSql = whereClauses.length > 0 ? `WHERE ${whereClauses.join(' AND ')}` : '';

        const result = await db.query(
            `SELECT a."auditLogId",
                    a."performedBy",
                    p."fullName" AS "performedByName",
                    p.email AS "performedByEmail",
                    p.role AS "performedByRole",
                    a.action,
                    a."targetId",
                    a.details,
                    a."ipAddress",
                    a."userAgent",
                    a.metadata,
                    a."createdAt"
             FROM "auditLogs" a
             LEFT JOIN profiles p ON p.id = a."performedBy"
             ${whereSql}
             ORDER BY a."createdAt" DESC
             LIMIT $${params.length}`,
            params
        );

        return res.json(result.rows);
    } catch (err) {
        console.error('Error fetching audit logs:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

module.exports = router;

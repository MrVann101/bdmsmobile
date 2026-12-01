const crypto = require('crypto');
const express = require('express');
const bcrypt = require('bcrypt');
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { writeAuditLog } = require('../services/auditLogService');
const { isValidUuid } = require('../utils/validators');

const router = express.Router();

const ALLOWED_ROLES = new Set(['resident', 'staff', 'admin']);
const CREATABLE_ROLES = new Set(['staff', 'admin']);

// Strictly excludes passwordHash, ctcNumber, ctcOrNumber, and disabilities
const SAFE_ADMIN_USER_COLUMNS = `
    id, username, "fullName", email, "mobileNumber",
    purok, role, "registrationMethod", "isActive", "createdAt"
`;

function generateTemporaryPassword(length = 12) {
    const upper = 'ABCDEFGHJKLMNPQRSTUVWXYZ';
    const lower = 'abcdefghijkmnopqrstuvwxyz';
    const digits = '23456789';
    const specials = '!@#$%&*?';
    const all = upper + lower + digits + specials;

    const chars = [
        upper[crypto.randomInt(0, upper.length)],
        lower[crypto.randomInt(0, lower.length)],
        digits[crypto.randomInt(0, digits.length)],
        specials[crypto.randomInt(0, specials.length)]
    ];
    while (chars.length < length) {
        chars.push(all[crypto.randomInt(0, all.length)]);
    }
    for (let i = chars.length - 1; i > 0; i--) {
        const j = crypto.randomInt(0, i + 1);
        const tmp = chars[i];
        chars[i] = chars[j];
        chars[j] = tmp;
    }
    return chars.join('');
}

router.get('/users', authenticateToken, requireRole('admin'), async (req, res) => {
    try {
        const q = typeof req.query.q === 'string' ? req.query.q.trim() : '';
        const result = await db.query(
            `SELECT ${SAFE_ADMIN_USER_COLUMNS}
             FROM profiles
             WHERE $1 = ''
                OR "fullName" ILIKE $2
                OR email ILIKE $2
                OR username ILIKE $2
                OR COALESCE(purok, '') ILIKE $2
             ORDER BY "createdAt" DESC`,
            [q, `%${q}%`]
        );
        return res.json(result.rows);
    } catch (err) {
        console.error('Error searching users:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.post('/users', authenticateToken, requireRole('admin'), async (req, res) => {
    const body = req.body || {};
    const fullName = typeof body.fullName === 'string' ? body.fullName.trim() : '';
    const email = typeof body.email === 'string' ? body.email.trim().toLowerCase() : '';
    const mobileNumber = typeof body.mobileNumber === 'string' && body.mobileNumber.trim()
        ? body.mobileNumber.trim()
        : null;
    const purok = typeof body.purok === 'string' && body.purok.trim()
        ? body.purok.trim()
        : null;
    const role = typeof body.role === 'string' && body.role.trim()
        ? body.role.trim().toLowerCase()
        : 'staff';

    if (!fullName || !email) {
        return res.status(400).json({ error: 'fullName and email are required' });
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
        return res.status(400).json({ error: 'A valid email address is required' });
    }
    if (!CREATABLE_ROLES.has(role)) {
        return res.status(400).json({ error: 'Role must be staff or admin' });
    }

    const baseUsername = typeof body.username === 'string' && body.username.trim()
        ? body.username.trim()
        : email.split('@')[0];
    const temporaryPassword = generateTemporaryPassword(12);

    const client = await db.pool.connect();
    try {
        await client.query('BEGIN');

        if (purok) {
            const purokRes = await client.query('SELECT name FROM puroks WHERE name = $1', [purok]);
            if (purokRes.rows.length === 0) {
                await client.query('ROLLBACK');
                return res.status(400).json({ error: 'Selected Purok does not exist' });
            }
        }

        const salt = await bcrypt.genSalt(10);
        const passwordHash = await bcrypt.hash(temporaryPassword, salt);

        const inserted = await client.query(
            `INSERT INTO profiles
                (username, "fullName", email, "passwordHash", "mobileNumber", purok, role, "registeredBy")
             VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
             RETURNING ${SAFE_ADMIN_USER_COLUMNS}`,
            [baseUsername, fullName, email, passwordHash, mobileNumber, purok, role, req.user.id]
        );
        const createdUser = inserted.rows[0];

        await writeAuditLog(
            req,
            'ADMIN_USER_CREATED',
            createdUser.id,
            `Created ${role} account for ${createdUser.fullName} (${createdUser.email})`,
            { role: createdUser.role, purok: createdUser.purok },
            client
        );

        await client.query('COMMIT');

        // Return temporaryPassword ONCE on the Credential Slip; never stored or logged in plaintext.
        return res.status(201).json({
            user: createdUser,
            temporaryPassword
        });
    } catch (err) {
        try {
            await client.query('ROLLBACK');
        } catch (_rollbackErr) {
            // ignore rollback failure
        }
        console.error('Error creating admin/staff user:', err);
        if (err && err.code === '23505') {
            return res.status(409).json({ error: 'Email or username already exists' });
        }
        return res.status(500).json({ error: 'Server error' });
    } finally {
        client.release();
    }
});

router.patch('/users/:id/role', authenticateToken, requireRole('admin'), async (req, res) => {
    if (!isValidUuid(req.params.id)) {
        return res.status(400).json({ error: 'Invalid user ID' });
    }

    const role = typeof (req.body || {}).role === 'string'
        ? req.body.role.trim().toLowerCase()
        : '';
    if (!ALLOWED_ROLES.has(role)) {
        return res.status(400).json({ error: 'Role must be one of: resident, staff, admin' });
    }
    if (req.params.id === req.user.id && role !== 'admin') {
        return res.status(400).json({ error: 'You cannot change your own admin role' });
    }

    const client = await db.pool.connect();
    try {
        await client.query('BEGIN');

        const existingRes = await client.query(
            'SELECT id, "fullName", email, role FROM profiles WHERE id = $1 FOR UPDATE',
            [req.params.id]
        );
        if (existingRes.rows.length === 0) {
            await client.query('ROLLBACK');
            return res.status(404).json({ error: 'User not found' });
        }

        const existing = existingRes.rows[0];
        const updatedRes = await client.query(
            `UPDATE profiles
             SET role = $1
             WHERE id = $2
             RETURNING ${SAFE_ADMIN_USER_COLUMNS}`,
            [role, req.params.id]
        );
        const updated = updatedRes.rows[0];

        await writeAuditLog(
            req,
            'USER_ROLE_CHANGED',
            updated.id,
            `Changed role for ${updated.fullName} (${updated.email}) from ${existing.role} to ${role}`,
            { previousRole: existing.role, newRole: role },
            client
        );

        await client.query('COMMIT');
        return res.json(updated);
    } catch (err) {
        try {
            await client.query('ROLLBACK');
        } catch (_rollbackErr) {
            // ignore rollback failure
        }
        console.error('Error updating user role:', err);
        return res.status(500).json({ error: 'Server error' });
    } finally {
        client.release();
    }
});

router.patch('/users/:id/active', authenticateToken, requireRole('admin'), async (req, res) => {
    if (!isValidUuid(req.params.id)) {
        return res.status(400).json({ error: 'Invalid user ID' });
    }

    const rawActive = (req.body || {}).isActive;
    if (typeof rawActive !== 'boolean') {
        return res.status(400).json({ error: 'isActive boolean is required' });
    }
    if (req.params.id === req.user.id && !rawActive) {
        return res.status(400).json({ error: 'You cannot deactivate your own admin account' });
    }

    const client = await db.pool.connect();
    try {
        await client.query('BEGIN');

        const existingRes = await client.query(
            'SELECT id, "fullName", email, "isActive" FROM profiles WHERE id = $1 FOR UPDATE',
            [req.params.id]
        );
        if (existingRes.rows.length === 0) {
            await client.query('ROLLBACK');
            return res.status(404).json({ error: 'User not found' });
        }

        const existing = existingRes.rows[0];
        const updatedRes = await client.query(
            `UPDATE profiles
             SET "isActive" = $1
             WHERE id = $2
             RETURNING ${SAFE_ADMIN_USER_COLUMNS}`,
            [rawActive, req.params.id]
        );
        const updated = updatedRes.rows[0];

        await writeAuditLog(
            req,
            'USER_ACTIVE_CHANGED',
            updated.id,
            `${rawActive ? 'Activated' : 'Deactivated'} account for ${updated.fullName} (${updated.email})`,
            { previousActive: existing.isActive, isActive: rawActive },
            client
        );

        await client.query('COMMIT');
        return res.json(updated);
    } catch (err) {
        try {
            await client.query('ROLLBACK');
        } catch (_rollbackErr) {
            // ignore rollback failure
        }
        console.error('Error updating user active status:', err);
        return res.status(500).json({ error: 'Server error' });
    } finally {
        client.release();
    }
});

module.exports = router;

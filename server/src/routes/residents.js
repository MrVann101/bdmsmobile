const crypto = require('crypto');
const bcrypt = require('bcrypt');
const express = require('express');
const db = require('../config/db');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { writeAuditLog } = require('../services/auditLogService');
const { isValidIsoDate } = require('../utils/validators');

const router = express.Router();

// Strictly excludes passwordHash, ctcNumber, ctcOrNumber, disabilities
const SAFE_RESIDENT_COLUMNS = `
    id, username, "fullName", email, "mobileNumber", sex, birthdate,
    "civilStatus", citizenship, birthplace, purok, address,
    "residencyType", "residencyPeriod", sector, "avatarUrl",
    role, "registrationMethod", "registeredBy", "isActive", "createdAt"
`;

function generateTemporaryPassword() {
    const upper = 'ABCDEFGHJKLMNPQRSTUVWXYZ';
    const lower = 'abcdefghijkmnopqrstuvwxyz';
    const digits = '23456789';
    const specials = '!@#$%&*';
    const all = upper + lower + digits + specials;

    const chars = [
        upper[crypto.randomInt(0, upper.length)],
        lower[crypto.randomInt(0, lower.length)],
        digits[crypto.randomInt(0, digits.length)],
        specials[crypto.randomInt(0, specials.length)]
    ];
    for (let i = 0; i < 8; i++) {
        chars.push(all[crypto.randomInt(0, all.length)]);
    }
    // Fisher-Yates shuffle
    for (let i = chars.length - 1; i > 0; i--) {
        const j = crypto.randomInt(0, i + 1);
        const tmp = chars[i];
        chars[i] = chars[j];
        chars[j] = tmp;
    }
    return chars.join('');
}

function deriveUsername(rawUsername, email, fullName) {
    if (typeof rawUsername === 'string' && rawUsername.trim()) {
        return rawUsername.trim().toLowerCase().replace(/[^a-z0-9._-]/g, '');
    }
    const baseSource = (typeof email === 'string' && email.includes('@'))
        ? email.split('@')[0]
        : String(fullName || 'resident');
    const cleanBase = baseSource.toLowerCase().replace(/[^a-z0-9]/g, '').slice(0, 18) || 'resident';
    const suffix = crypto.randomInt(1000, 9999);
    return `${cleanBase}${suffix}`;
}

function normalizeTextArray(input) {
    if (input === undefined || input === null || input === '') return null;
    if (Array.isArray(input)) {
        const cleaned = input.map((v) => String(v).trim()).filter(Boolean);
        return cleaned.length > 0 ? cleaned : null;
    }
    if (typeof input === 'string') {
        const cleaned = input.split(',').map((v) => v.trim()).filter(Boolean);
        return cleaned.length > 0 ? cleaned : null;
    }
    return null;
}

// GET /api/residents/search?q=&purok=
router.get('/search', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    try {
        const q = typeof req.query.q === 'string' ? req.query.q.trim() : '';
        const purok = typeof req.query.purok === 'string' ? req.query.purok.trim() : '';

        const conditions = ['role = $1', '"isActive" = true'];
        const params = ['resident'];

        if (purok) {
            params.push(purok);
            conditions.push(`purok = $${params.length}`);
        }

        if (q) {
            params.push(`%${q}%`);
            const idx = params.length;
            conditions.push(
                `("fullName" ILIKE $${idx} OR email ILIKE $${idx} OR COALESCE("mobileNumber", '') ILIKE $${idx} OR username ILIKE $${idx})`
            );
        }

        const result = await db.query(
            `SELECT ${SAFE_RESIDENT_COLUMNS}
             FROM profiles
             WHERE ${conditions.join(' AND ')}
             ORDER BY "fullName" ASC
             LIMIT 100`,
            params
        );

        return res.json(result.rows);
    } catch (err) {
        console.error('Error searching residents:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

// POST /api/residents/walk-in
router.post('/walk-in', authenticateToken, requireRole('staff', 'admin'), async (req, res) => {
    try {
        const body = req.body || {};
        const fullName = typeof body.fullName === 'string' ? body.fullName.trim() : '';
        const email = typeof body.email === 'string' ? body.email.trim().toLowerCase() : '';
        const purok = typeof body.purok === 'string' ? body.purok.trim() : '';
        const mobileNumber = typeof body.mobileNumber === 'string' ? body.mobileNumber.trim() : null;
        const sex = typeof body.sex === 'string' && body.sex.trim() ? body.sex.trim() : null;
        const birthdate = typeof body.birthdate === 'string' && body.birthdate.trim() ? body.birthdate.trim() : null;
        const civilStatus = typeof body.civilStatus === 'string' && body.civilStatus.trim() ? body.civilStatus.trim() : null;
        const citizenship = typeof body.citizenship === 'string' && body.citizenship.trim() ? body.citizenship.trim() : null;
        const birthplace = typeof body.birthplace === 'string' && body.birthplace.trim() ? body.birthplace.trim() : null;
        const address = typeof body.address === 'string' && body.address.trim() ? body.address.trim() : null;
        const residencyType = typeof body.residencyType === 'string' && body.residencyType.trim() ? body.residencyType.trim() : null;
        const residencyPeriod = typeof body.residencyPeriod === 'string' && body.residencyPeriod.trim() ? body.residencyPeriod.trim() : null;
        const sector = normalizeTextArray(body.sector);

        if (!fullName) {
            return res.status(400).json({ error: 'Full name is required' });
        }
        if (!email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
            return res.status(400).json({ error: 'A valid email address is required' });
        }
        if (!purok) {
            return res.status(400).json({ error: 'Purok is required' });
        }
        if (birthdate && !isValidIsoDate(birthdate)) {
            return res.status(400).json({ error: 'birthdate must be a valid YYYY-MM-DD date not in the future' });
        }

        // Validate purok exists in lookup table
        const purokCheck = await db.query('SELECT name FROM puroks WHERE name = $1', [purok]);
        if (purokCheck.rows.length === 0) {
            return res.status(400).json({ error: `Invalid Purok: "${purok}"` });
        }

        const username = deriveUsername(body.username, email, fullName);
        const temporaryPassword = generateTemporaryPassword();
        const passwordHash = await bcrypt.hash(temporaryPassword, 10);

        const insertRes = await db.query(
            `INSERT INTO profiles (
                username, "fullName", email, "passwordHash", "mobileNumber",
                sex, birthdate, "civilStatus", citizenship, birthplace,
                purok, address, "residencyType", "residencyPeriod", sector,
                "consentAcceptedAt", role, "registrationMethod", "registeredBy", "isActive"
             ) VALUES (
                $1, $2, $3, $4, $5,
                $6, $7, $8, $9, $10,
                $11, $12, $13, $14, $15,
                now(), 'resident', 'walk_in', $16, true
             )
             RETURNING ${SAFE_RESIDENT_COLUMNS}`,
            [
                username,
                fullName,
                email,
                passwordHash,
                mobileNumber,
                sex,
                birthdate,
                civilStatus,
                citizenship,
                birthplace,
                purok,
                address,
                residencyType,
                residencyPeriod,
                sector,
                req.user.id
            ]
        );

        const created = insertRes.rows[0];

        // Never log temporaryPassword
        await writeAuditLog(
            req,
            'WALKIN_REGISTERED',
            created.id,
            `Registered walk-in resident ${created.fullName} (${created.purok})`,
            { email: created.email, purok: created.purok, registrationMethod: 'walk_in' }
        );

        return res.status(201).json({
            user: created,
            temporaryPassword
        });
    } catch (err) {
        if (err && err.code === '23505') {
            return res.status(409).json({ error: 'A resident with that email or username already exists' });
        }
        console.error('Error registering walk-in resident:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

module.exports = router;

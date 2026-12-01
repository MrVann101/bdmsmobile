const express = require('express');
const db = require('../config/db');
const fees = require('../config/fees');
const { authenticateToken, requireRole } = require('../middleware/auth');
const { uploadTemplateAssets, getUploadRelativePath } = require('../middleware/uploadMiddleware');
const { writeAuditLog } = require('../services/auditLogService');
const { unlinkFilesSafe } = require('../utils/validators');

const router = express.Router();

function resolveDocumentType(rawParam) {
    if (typeof rawParam !== 'string') return '';
    const trimmed = rawParam.trim();
    if (!trimmed) return '';
    if (Object.prototype.hasOwnProperty.call(fees, trimmed)) {
        return trimmed;
    }
    const lower = trimmed.toLowerCase();
    const matched = Object.keys(fees).find((k) => k.toLowerCase() === lower);
    return matched || '';
}

router.get('/:documentType', authenticateToken, async (req, res) => {
    try {
        const documentType = resolveDocumentType(req.params.documentType);
        if (!documentType) {
            return res.status(400).json({ error: 'Unknown documentType' });
        }

        const result = await db.query(
            `SELECT "templateId", "documentType", "sealUrl", "signatureUrl",
                    "officialName", "officialTitle", "updatedAt"
             FROM "certificateTemplates"
             WHERE "documentType" = $1
             ORDER BY "updatedAt" DESC
             LIMIT 1`,
            [documentType]
        );

        if (result.rows.length === 0) {
            return res.json({
                templateId: null,
                documentType,
                sealUrl: null,
                signatureUrl: null,
                officialName: null,
                officialTitle: null,
                updatedAt: null
            });
        }

        return res.json(result.rows[0]);
    } catch (err) {
        console.error('Error fetching certificate template:', err);
        return res.status(500).json({ error: 'Server error' });
    }
});

router.put(
    '/:documentType',
    authenticateToken,
    requireRole('admin'),
    uploadTemplateAssets,
    async (req, res) => {
        const documentType = resolveDocumentType(req.params.documentType);
        if (!documentType) {
            unlinkFilesSafe(req);
            return res.status(400).json({ error: 'Unknown documentType' });
        }

        const body = req.body || {};
        const officialName = typeof body.officialName === 'string' && body.officialName.trim()
            ? body.officialName.trim()
            : null;
        const officialTitle = typeof body.officialTitle === 'string' && body.officialTitle.trim()
            ? body.officialTitle.trim()
            : null;

        if (!officialName || !officialTitle) {
            unlinkFilesSafe(req);
            return res.status(400).json({ error: 'officialName and officialTitle are required' });
        }

        const files = req.files || {};
        const sealFile = Array.isArray(files.seal) && files.seal.length > 0 ? files.seal[0] : null;
        const sigFile = Array.isArray(files.signature) && files.signature.length > 0 ? files.signature[0] : null;
        const uploadedSealUrl = sealFile ? getUploadRelativePath('templates', sealFile.filename) : null;
        const uploadedSigUrl = sigFile ? getUploadRelativePath('templates', sigFile.filename) : null;

        const client = await db.pool.connect();
        try {
            await client.query('BEGIN');

            const existingRes = await client.query(
                `SELECT "templateId", "sealUrl", "signatureUrl"
                 FROM "certificateTemplates"
                 WHERE "documentType" = $1
                 ORDER BY "updatedAt" DESC
                 LIMIT 1
                 FOR UPDATE`,
                [documentType]
            );

            let saved;
            if (existingRes.rows.length > 0) {
                const existing = existingRes.rows[0];
                const nextSealUrl = uploadedSealUrl || existing.sealUrl || null;
                const nextSigUrl = uploadedSigUrl || existing.signatureUrl || null;
                const updated = await client.query(
                    `UPDATE "certificateTemplates"
                     SET "sealUrl" = $1,
                         "signatureUrl" = $2,
                         "officialName" = $3,
                         "officialTitle" = $4,
                         "updatedAt" = now()
                     WHERE "templateId" = $5
                     RETURNING "templateId", "documentType", "sealUrl", "signatureUrl",
                               "officialName", "officialTitle", "updatedAt"`,
                    [nextSealUrl, nextSigUrl, officialName, officialTitle, existing.templateId]
                );
                saved = updated.rows[0];
            } else {
                const inserted = await client.query(
                    `INSERT INTO "certificateTemplates"
                        ("documentType", "sealUrl", "signatureUrl", "officialName", "officialTitle", "updatedAt")
                     VALUES ($1, $2, $3, $4, $5, now())
                     RETURNING "templateId", "documentType", "sealUrl", "signatureUrl",
                               "officialName", "officialTitle", "updatedAt"`,
                    [documentType, uploadedSealUrl, uploadedSigUrl, officialName, officialTitle]
                );
                saved = inserted.rows[0];
            }

            await writeAuditLog(
                req,
                'TEMPLATE_UPDATED',
                saved.templateId,
                `Updated certificate template for ${documentType}`,
                {
                    documentType,
                    officialName,
                    officialTitle,
                    sealUpdated: Boolean(uploadedSealUrl),
                    signatureUpdated: Boolean(uploadedSigUrl)
                },
                client
            );

            await client.query('COMMIT');
            return res.json(saved);
        } catch (err) {
            try {
                await client.query('ROLLBACK');
            } catch (_rollbackErr) {
                // ignore rollback failure
            }
            unlinkFilesSafe(req);
            console.error('Error updating certificate template:', err);
            return res.status(500).json({ error: 'Server error' });
        } finally {
            client.release();
        }
    }
);

module.exports = router;

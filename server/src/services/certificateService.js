const fs = require('fs');
const path = require('path');
const PDFDocument = require('pdfkit');
const db = require('../config/db');
const { UPLOADS_ROOT, getUploadRelativePath } = require('../middleware/uploadMiddleware');

function resolveLocalAssetPath(assetUrl) {
    if (!assetUrl || typeof assetUrl !== 'string') return null;
    let clean = assetUrl.trim().replace(/\\/g, '/');
    clean = clean.replace(/^\/+/, '');
    if (clean.startsWith('api/uploads/')) {
        clean = clean.slice('api/uploads/'.length);
    } else if (clean.startsWith('uploads/')) {
        clean = clean.slice('uploads/'.length);
    } else {
        return null;
    }

    const resolved = path.resolve(UPLOADS_ROOT, clean);
    if (!resolved.startsWith(UPLOADS_ROOT + path.sep)) {
        return null;
    }
    return fs.existsSync(resolved) ? resolved : null;
}

function buildBodyParagraphs(request, resident) {
    const fullName = resident.fullName || 'Resident';
    const purok = resident.purok || 'Barangay';
    const address = resident.address ? `${resident.address}, ${purok}` : purok;
    const civilStatus = resident.civilStatus || 'of legal age';
    const citizenship = resident.citizenship || 'Filipino';
    const purpose = request.purpose || 'general legal purposes';

    switch (request.documentType) {
        case 'Certificate of Indigency':
            return [
                `This is to certify that ${fullName}, ${citizenship}, ${civilStatus}, is a bonafide resident of ${address}, and belongs to an indigent family in this Barangay.`,
                `This certification is issued upon the request of the above-named person for the purpose of: ${purpose}.`
            ];
        case 'Certificate of Residency':
            return [
                `This is to certify that ${fullName}, ${citizenship}, ${civilStatus}, is a permanent and bonafide resident of ${address}.`,
                `This certification is issued upon request for the purpose of: ${purpose}.`
            ];
        case 'Barangay ID Card':
            return [
                `This certifies that ${fullName}, residing at ${address}, is a registered resident eligible for issuance of an Official Barangay Identification Card.`,
                `Purpose / Notes: ${purpose}.`
            ];
        case 'Business Clearance': {
            const bizName = request.businessName || 'Registered Business';
            const bizType = request.businessType || 'Commercial Establishment';
            const bizAddr = request.businessAddress || address;
            return [
                `This is to certify that "${bizName}" (${bizType}), operated by ${fullName} and located at ${bizAddr}, has complied with barangay requirements and is hereby granted Barangay Business Clearance.`,
                `Purpose: ${purpose}.`
            ];
        }
        case 'Barangay Clearance':
        default:
            return [
                `This is to certify that ${fullName}, ${citizenship}, ${civilStatus}, is a bonafide resident of ${address} and has no derogatory record on file in this Barangay as of the date of issuance.`,
                `This clearance is issued upon the request of the above-named individual for: ${purpose}.`
            ];
    }
}

async function fetchTemplateForType(documentType, client = db) {
    const res = await client.query(
        'SELECT * FROM "certificateTemplates" WHERE "documentType" = $1 ORDER BY "updatedAt" DESC LIMIT 1',
        [documentType]
    );
    return res.rows[0] || null;
}

async function generateCertificatePdf({ request, resident, template = null }) {
    const certDir = path.resolve(UPLOADS_ROOT, 'certificates');
    fs.mkdirSync(certDir, { recursive: true });

    const tpl = template || (await fetchTemplateForType(request.documentType));
    const safeControl = String(request.controlNumber || request.requestId || 'CERT')
        .replace(/[^A-Za-z0-9_-]/g, '_');
    const filename = `cert-${safeControl}-${Date.now()}.pdf`;
    const absolutePath = path.join(certDir, filename);
    const relativePath = getUploadRelativePath('certificates', filename);

    await new Promise((resolve, reject) => {
        const doc = new PDFDocument({ size: 'A4', margin: 56 });
        const stream = fs.createWriteStream(absolutePath);

        stream.on('finish', resolve);
        stream.on('error', reject);
        doc.on('error', reject);

        doc.pipe(stream);

        // Optional barangay seal on top-left
        const sealPath = tpl ? resolveLocalAssetPath(tpl.sealUrl) : null;
        if (sealPath) {
            try {
                doc.image(sealPath, 56, 48, { width: 64, height: 64 });
            } catch (_imgErr) {
                // Skip unreadable image asset gracefully
            }
        }

        // Header block
        doc.font('Helvetica').fontSize(10).fillColor('#52525B')
            .text('REPUBLIC OF THE PHILIPPINES', { align: 'center' })
            .text('OFFICE OF THE PUNONG BARANGAY', { align: 'center' });

        doc.moveDown(0.5);
        doc.font('Helvetica-Bold').fontSize(20).fillColor('#047857')
            .text((request.documentType || 'BARANGAY CERTIFICATE').toUpperCase(), { align: 'center' });

        doc.moveDown(0.3);
        doc.moveTo(56, doc.y).lineTo(539, doc.y).strokeColor('#059669').lineWidth(1.5).stroke();
        doc.moveDown(1.2);

        // Metadata row
        const issuedDate = new Date().toLocaleDateString('en-US', {
            year: 'numeric',
            month: 'long',
            day: 'numeric'
        });
        doc.font('Helvetica-Bold').fontSize(10).fillColor('#171717')
            .text(`Control Number: `, { continued: true })
            .font('Helvetica').text(request.controlNumber || 'N/A');
        doc.font('Helvetica-Bold').text(`Date Issued: `, { continued: true })
            .font('Helvetica').text(issuedDate);
        if (request.paymentOrNumber) {
            doc.font('Helvetica-Bold').text(`Official Receipt No.: `, { continued: true })
                .font('Helvetica').text(request.paymentOrNumber);
        }

        doc.moveDown(1.5);
        doc.font('Helvetica-Bold').fontSize(12).fillColor('#171717')
            .text('TO WHOM IT MAY CONCERN:');
        doc.moveDown(0.8);

        const paragraphs = buildBodyParagraphs(request, resident);
        doc.font('Helvetica').fontSize(12).fillColor('#171717');
        for (const paragraph of paragraphs) {
            doc.text(paragraph, { align: 'justify', lineGap: 5 });
            doc.moveDown(0.9);
        }

        doc.text(`Issued this ${issuedDate} at the Barangay Hall.`, { lineGap: 4 });
        doc.moveDown(2.5);

        // Signature block aligned right
        const sigBlockX = 320;
        const sigPath = tpl ? resolveLocalAssetPath(tpl.signatureUrl) : null;
        if (sigPath) {
            try {
                doc.image(sigPath, sigBlockX + 20, doc.y, { width: 140, height: 48 });
                doc.moveDown(3.2);
            } catch (_sigErr) {
                doc.moveDown(2.2);
            }
        } else {
            doc.moveDown(2.2);
        }

        const officialName = (tpl && tpl.officialName) || 'Punong Barangay';
        const officialTitle = (tpl && tpl.officialTitle) || 'Barangay Captain';

        doc.moveTo(sigBlockX, doc.y).lineTo(530, doc.y).strokeColor('#171717').lineWidth(0.8).stroke();
        doc.moveDown(0.3);
        doc.font('Helvetica-Bold').fontSize(11).fillColor('#171717')
            .text(officialName, sigBlockX, doc.y, { width: 210, align: 'center' });
        doc.font('Helvetica').fontSize(10).fillColor('#52525B')
            .text(officialTitle, sigBlockX, doc.y, { width: 210, align: 'center' });

        // Footer
        doc.fontSize(8).fillColor('#A1A1AA')
            .text(
                `Generated via BDMS Mobile • Request ID: ${request.requestId} • Walk-In: ${request.isWalkIn ? 'Yes' : 'No'}`,
                56,
                770,
                { width: 483, align: 'center' }
            );

        doc.end();
    });

    return { relativePath, absolutePath };
}

module.exports = {
    generateCertificatePdf,
    fetchTemplateForType
};

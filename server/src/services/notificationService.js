const db = require('../config/db');
const emailService = require('./emailService');

let ioInstance = null;

function setIo(io) {
    ioInstance = io;
}

function getIo() {
    return ioInstance;
}

function emitToUser(userId, eventName, payload) {
    if (ioInstance && userId) {
        ioInstance.to(`notifications:${userId}`).emit(eventName, payload);
    }
}

async function pushInApp({
    userId,
    title,
    message,
    type,
    relatedId = null,
    deliveryStatus = 'sent',
    client = db
}) {
    const result = await client.query(
        `INSERT INTO notifications ("userId", title, message, type, "relatedId", "deliveryStatus")
         VALUES ($1, $2, $3, $4, $5, $6)
         RETURNING *`,
        [userId, title, message, type, relatedId, deliveryStatus]
    );
    const notification = result.rows[0];
    emitToUser(userId, 'notification:new', notification);
    return notification;
}

async function sendNotificationEmail({
    notificationId,
    toEmail,
    subject,
    html,
    text,
    attachments = null
}) {
    const result = await emailService.sendEmail({
        to: toEmail,
        subject,
        html,
        text,
        attachments
    });

    const nextStatus = result.success ? 'sent' : 'failed';
    const failureReason = result.success ? null : result.error;

    const updated = await db.query(
        `UPDATE notifications
         SET "deliveryStatus" = $1,
             "deliveryAttempts" = "deliveryAttempts" + 1,
             "lastAttemptAt" = now(),
             "failureReason" = $2
         WHERE "notificationId" = $3
         RETURNING *`,
        [nextStatus, failureReason, notificationId]
    );

    return {
        success: result.success,
        error: result.error || null,
        notification: updated.rows[0] || null
    };
}

function escapeHtml(value) {
    return String(value || '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

async function notifyUser({
    userId,
    email = null,
    title,
    message,
    type,
    relatedId = null,
    sendEmailFlag = true,
    subject = null,
    html = null,
    text = null,
    attachments = null,
    client = db
}) {
    const shouldEmail = Boolean(sendEmailFlag && email);
    const notification = await pushInApp({
        userId,
        title,
        message,
        type,
        relatedId,
        deliveryStatus: shouldEmail ? 'pending' : 'sent',
        client
    });

    if (shouldEmail && client === db) {
        return sendNotificationEmail({
            notificationId: notification.notificationId,
            toEmail: email,
            subject: subject || title,
            text: text || message,
            html: html || `<p>${escapeHtml(message)}</p>`,
            attachments
        });
    }

    return { success: true, notification };
}

/**
 * Broadcasts a notification to all active residents in a Purok (or barangay-wide)
 * using a FIFO queue to preserve ordered delivery.
 */
async function broadcastToPurok({
    purok = null,
    title,
    message,
    type = 'announcement',
    relatedId = null,
    sendEmailFlag = true
}) {
    let query = 'SELECT id, email FROM profiles WHERE role = $1 AND "isActive" = true';
    const params = ['resident'];

    if (Array.isArray(purok) && purok.length > 0) {
        query += ' AND purok = ANY($2)';
        params.push(purok);
    } else if (typeof purok === 'string' && purok.trim().length > 0) {
        query += ' AND purok = $2';
        params.push(purok.trim());
    }

    const recipientsRes = await db.query(query, params);
    const fifoQueue = [...recipientsRes.rows];
    const results = [];

    while (fifoQueue.length > 0) {
        const recipient = fifoQueue.shift();
        const outcome = await notifyUser({
            userId: recipient.id,
            email: recipient.email,
            title,
            message,
            type,
            relatedId,
            sendEmailFlag
        });
        results.push(outcome);
    }

    return results;
}

async function retryNotificationEmail(notificationId) {
    const lookup = await db.query(
        `SELECT n."notificationId", n.title, n.message, n."deliveryStatus", p.email
         FROM notifications n
         JOIN profiles p ON p.id = n."userId"
         WHERE n."notificationId" = $1`,
        [notificationId]
    );
    if (lookup.rows.length === 0) {
        return { found: false, invalidState: false, success: false, error: 'Notification not found', notification: null };
    }

    const row = lookup.rows[0];
    if (row.deliveryStatus !== 'failed') {
        return {
            found: true,
            invalidState: true,
            success: false,
            error: 'Only failed notifications can be retried',
            notification: row
        };
    }

    const result = await sendNotificationEmail({
        notificationId: row.notificationId,
        toEmail: row.email,
        subject: row.title,
        text: row.message,
        html: `<p>${row.message}</p>`
    });
    return {
        found: true,
        invalidState: false,
        ...result
    };
}

async function cancelNotification(notificationId, client = db) {
    const lookup = await client.query(
        'SELECT "notificationId", "deliveryStatus" FROM notifications WHERE "notificationId" = $1',
        [notificationId]
    );
    if (lookup.rows.length === 0) {
        return { found: false, invalidState: false, notification: null };
    }
    if (lookup.rows[0].deliveryStatus !== 'pending') {
        return { found: true, invalidState: true, notification: lookup.rows[0] };
    }

    const updated = await client.query(
        `UPDATE notifications
         SET "deliveryStatus" = 'cancelled'
         WHERE "notificationId" = $1 AND "deliveryStatus" = 'pending'
         RETURNING *`,
        [notificationId]
    );
    return {
        found: true,
        invalidState: updated.rows.length === 0,
        notification: updated.rows[0] || lookup.rows[0]
    };
}

module.exports = {
    setIo,
    getIo,
    emitToUser,
    pushInApp,
    sendNotificationEmail,
    retryNotificationEmail,
    cancelNotification,
    notifyUser,
    broadcastToPurok
};

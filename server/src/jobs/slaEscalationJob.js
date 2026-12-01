const cron = require('node-cron');
const db = require('../config/db');
const notificationService = require('../services/notificationService');

/**
 * Escalates all overdue pending complaints to high priority, notifies all active
 * staff/admin accounts (not residents), and records an audit log entry.
 * Exported standalone so tests can invoke it directly without waiting for cron.
 */
async function runSlaEscalationScan(dbClient = db) {
    const escalatedRes = await dbClient.query(
        `UPDATE complaints
         SET priority = 'high',
             "escalatedAt" = now()
         WHERE status = 'pending'
           AND "slaDueAt" < now()
           AND "escalatedAt" IS NULL
         RETURNING *`
    );

    const escalatedComplaints = escalatedRes.rows || [];
    if (escalatedComplaints.length === 0) {
        return { escalatedCount: 0, escalatedComplaints: [] };
    }

    const staffRes = await dbClient.query(
        `SELECT id, email, role
         FROM profiles
         WHERE role IN ('staff', 'admin') AND "isActive" = true
         ORDER BY (role = 'admin') DESC, "createdAt" ASC`
    );
    const staffMembers = staffRes.rows || [];
    const systemActorId = staffMembers.length > 0 ? staffMembers[0].id : null;

    for (const complaint of escalatedComplaints) {
        const title = `SLA Breached: ${complaint.category} complaint`;
        const message = `Complaint in ${complaint.purok || 'Barangay'} exceeded its SLA deadline and has been escalated to HIGH priority.`;

        for (const member of staffMembers) {
            try {
                await notificationService.notifyUser({
                    userId: member.id,
                    email: member.email,
                    title,
                    message,
                    type: 'complaint',
                    relatedId: complaint.complaintId,
                    sendEmailFlag: true
                });
            } catch (notifyErr) {
                console.error(`Failed to notify staff ${member.id} of SLA escalation:`, notifyErr);
            }
        }

        if (systemActorId) {
            try {
                await dbClient.query(
                    `INSERT INTO "auditLogs"
                        ("performedBy", action, "targetId", details, "ipAddress", "userAgent", metadata)
                     VALUES ($1, $2, $3, $4, $5, $6, $7)`,
                    [
                        systemActorId,
                        'COMPLAINT_ESCALATED',
                        complaint.complaintId,
                        `Auto-escalated overdue ${complaint.category} complaint to high priority`,
                        '127.0.0.1',
                        'bdms-sla-cron',
                        JSON.stringify({
                            category: complaint.category,
                            purok: complaint.purok,
                            slaDueAt: complaint.slaDueAt
                        })
                    ]
                );
            } catch (auditErr) {
                console.error(`Failed to write audit log for escalated complaint ${complaint.complaintId}:`, auditErr);
            }
        }
    }

    return {
        escalatedCount: escalatedComplaints.length,
        escalatedComplaints
    };
}

let scheduledTask = null;

function startSlaEscalationJob() {
    if (scheduledTask) {
        return scheduledTask;
    }
    // Runs every hour on the hour
    scheduledTask = cron.schedule('0 * * * *', async () => {
        try {
            const { escalatedCount } = await runSlaEscalationScan();
            if (escalatedCount > 0) {
                console.log(`[SLA Job] Escalated ${escalatedCount} overdue complaint(s) to high priority.`);
            }
        } catch (err) {
            console.error('[SLA Job] Escalation scan error:', err);
        }
    });
    return scheduledTask;
}

module.exports = {
    runSlaEscalationScan,
    startSlaEscalationJob
};

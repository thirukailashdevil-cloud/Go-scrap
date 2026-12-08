/// <reference path="../pb_data/types.d.ts" />

// Block check before creating a message: neither participant may have blocked the other.
onRecordCreateRequest((e) => {
    const convId = e.record.getString("conversation");
    const senderId = e.record.getString("sender");
    const conv = e.app.findRecordById("conversations", convId);
    const a = conv.getString("participant_a");
    const b = conv.getString("participant_b");
    const recipientId = senderId === a ? b : a;

    const blocks = e.app.findRecordsByFilter(
        "user_blocks",
        "(blocker = {:r} && blocked = {:s}) || (blocker = {:s} && blocked = {:r})",
        "",
        1,
        0,
        { r: recipientId, s: senderId }
    );

    if (blocks && blocks.length > 0) {
        throw new ForbiddenError("Messaging is blocked between these users.");
    }

    if (!e.record.getString("body") && !e.record.get("attachment")) {
        throw new BadRequestError("Message must contain text or an image attachment.");
    }

    e.next();
}, "messages");

// Sync conversation preview, unread counter, notification, and optional server-side FCM push.
onRecordAfterCreateSuccess((e) => {
    const app = e.app;
    const msg = e.record;
    const convId = msg.getString("conversation");
    const senderId = msg.getString("sender");

    try {
        const conv = app.findRecordById("conversations", convId);
        const a = conv.getString("participant_a");
        const b = conv.getString("participant_b");
        const recipientId = senderId === a ? b : a;

        const preview = msg.getString("body")
            ? msg.getString("body").slice(0, 140)
            : "Sent an image";

        conv.set("last_message", preview);
        conv.set("last_message_at", new Date().toISOString());
        conv.set("last_sender", senderId);
        if (recipientId === a) {
            conv.set("a_unread", (conv.getInt("a_unread") || 0) + 1);
        } else {
            conv.set("b_unread", (conv.getInt("b_unread") || 0) + 1);
        }
        app.save(conv);

        const notifCollection = app.findCollectionByNameOrId("notifications");
        const sender = app.findRecordById("users", senderId);
        const senderName = sender.getString("name") || "GO SCRAP Member";
        const notif = new Record(notifCollection);
        notif.set("user", recipientId);
        notif.set("title", senderName);
        notif.set("body", preview);
        notif.set("type", "chat");
        notif.set("reference_id", convId);
        notif.set("is_read", false);
        app.save(notif);

        const projectId = $os.getenv("FCM_PROJECT_ID");
        const bearerToken = $os.getenv("FCM_ACCESS_TOKEN");
        if (projectId && bearerToken) {
            const recipient = app.findRecordById("users", recipientId);
            const fcmToken = recipient.getString("fcm_token");
            if (fcmToken) {
                $http.send({
                    url: `https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`,
                    method: "POST",
                    headers: {
                        "Authorization": `Bearer ${bearerToken}`,
                        "Content-Type": "application/json",
                    },
                    body: JSON.stringify({
                        message: {
                            token: fcmToken,
                            notification: { title: senderName, body: preview },
                            data: { type: "chat", conversationId: convId, messageId: msg.id },
                        },
                    }),
                });
            }
        }
    } catch (err) {
        app.logger().error("goscrap-messaging after message create failed", "error", String(err));
    }

    e.next();
}, "messages");

// Create user notifications on pickup request creation and status changes.
onRecordAfterCreateSuccess((e) => {
    try {
        const notifCollection = e.app.findCollectionByNameOrId("notifications");
        const notif = new Record(notifCollection);
        notif.set("user", e.record.getString("user"));
        notif.set("title", "Pickup request received");
        notif.set("body", `Scheduled window: ${e.record.getString("preferred_date")} (${e.record.getString("time_window")}).`);
        notif.set("type", "pickup");
        notif.set("reference_id", e.record.id);
        notif.set("is_read", false);
        e.app.save(notif);
    } catch (err) {
        e.app.logger().error("pickup notification failed", "error", String(err));
    }
    e.next();
}, "pickup_requests");

onRecordAfterUpdateSuccess((e) => {
    try {
        const status = e.record.getString("status");
        const notifCollection = e.app.findCollectionByNameOrId("notifications");
        const notif = new Record(notifCollection);
        notif.set("user", e.record.getString("user"));
        notif.set("title", `Pickup status: ${status.replace("_", " ")}`);
        notif.set("body", `Your pickup request for ${e.record.getString("preferred_date")} is now ${status.replace("_", " ")}.`);
        notif.set("type", "pickup");
        notif.set("reference_id", e.record.id);
        notif.set("is_read", false);
        e.app.save(notif);
    } catch (err) {
        e.app.logger().error("pickup update notification failed", "error", String(err));
    }
    e.next();
}, "pickup_requests");

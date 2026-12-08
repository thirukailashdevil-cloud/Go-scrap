/// <reference path="../pb_data/types.d.ts" />
migrate((app) => {
    const users = app.findCollectionByNameOrId("users");

    try {
        app.findCollectionByNameOrId("notifications");
    } catch (_) {
        const notifications = new Collection({
            name: "notifications",
            type: "base",
            listRule: "user = @request.auth.id",
            viewRule: "user = @request.auth.id",
            createRule: null,
            updateRule: "user = @request.auth.id",
            deleteRule: "user = @request.auth.id",
            fields: [
                { name: "user", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "title", type: "text", required: true, max: 150 },
                { name: "body", type: "text", required: true, max: 500 },
                { name: "type", type: "select", required: true, maxSelect: 1, values: ["pickup", "chat", "system"] },
                { name: "reference_id", type: "text", max: 64 },
                { name: "is_read", type: "bool" },
                { name: "created", type: "autodate", onCreate: true, onUpdate: false },
                { name: "updated", type: "autodate", onCreate: true, onUpdate: true },
            ],
            indexes: [
                "CREATE INDEX idx_notifications_user_created ON notifications (user, created)",
            ],
        });
        app.save(notifications);
    }

    try {
        app.findCollectionByNameOrId("support_tickets");
    } catch (_) {
        const tickets = new Collection({
            name: "support_tickets",
            type: "base",
            listRule: "user = @request.auth.id",
            viewRule: "user = @request.auth.id",
            createRule: '@request.auth.id != "" && user = @request.auth.id && status = "open"',
            updateRule: null,
            deleteRule: null,
            fields: [
                { name: "user", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "subject", type: "text", required: true, max: 150 },
                { name: "category", type: "select", required: true, maxSelect: 1, values: ["Pickup issue", "Account & App", "Partnership", "Safety / Report", "Other"] },
                { name: "message", type: "text", required: true, max: 2000 },
                { name: "status", type: "select", required: true, maxSelect: 1, values: ["open", "in_review", "resolved"] },
                { name: "created", type: "autodate", onCreate: true, onUpdate: false },
                { name: "updated", type: "autodate", onCreate: true, onUpdate: true },
            ],
        });
        app.save(tickets);
    }
}, (app) => {
    for (const name of ["support_tickets", "notifications"]) {
        try {
            app.delete(app.findCollectionByNameOrId(name));
        } catch (_) {}
    }
});

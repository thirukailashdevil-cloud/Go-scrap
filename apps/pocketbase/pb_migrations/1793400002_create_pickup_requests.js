/// <reference path="../pb_data/types.d.ts" />
migrate((app) => {
    try {
        app.findCollectionByNameOrId("pickup_requests");
        return;
    } catch (_) {
        // Collection does not exist yet.
    }

    const users = app.findCollectionByNameOrId("users");

    const c = new Collection({
        name: "pickup_requests",
        type: "base",
        listRule: "user = @request.auth.id",
        viewRule: "user = @request.auth.id",
        createRule: '@request.auth.id != "" && @request.body.user = @request.auth.id && @request.body.status = "pending"',
        updateRule: 'user = @request.auth.id && status = "pending" && @request.body.user = user && (@request.body.status = "cancelled" || @request.body.status = "pending")',
        deleteRule: null,
        fields: [
            { name: "user", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
            { name: "material_types", type: "json", required: true, maxSize: 4096 },
            { name: "address", type: "text", required: true, max: 500 },
            { name: "city", type: "text", required: true, max: 120 },
            { name: "phone", type: "text", required: true, max: 30 },
            { name: "preferred_date", type: "text", required: true, max: 10, pattern: "^[0-9]{4}-[0-9]{2}-[0-9]{2}$" },
            { name: "time_window", type: "select", required: true, maxSelect: 1, values: ["Morning: 9am–12pm", "Afternoon: 12pm–4pm", "Evening: 4pm–7pm"] },
            { name: "notes", type: "text", max: 2000 },
            { name: "photo", type: "file", maxSelect: 1, maxSize: 5242880, mimeTypes: ["image/jpeg", "image/png", "image/webp"] },
            { name: "status", type: "select", required: true, maxSelect: 1, values: ["pending", "scheduled", "in_progress", "completed", "cancelled"] },
            { name: "created", type: "autodate", onCreate: true, onUpdate: false },
            { name: "updated", type: "autodate", onCreate: true, onUpdate: true },
        ],
        indexes: [
            "CREATE INDEX idx_pickup_requests_user_created ON pickup_requests (user, created)",
        ],
    });

    app.save(c);
}, (app) => {
    const c = app.findCollectionByNameOrId("pickup_requests");
    app.delete(c);
});

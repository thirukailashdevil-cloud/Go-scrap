/// <reference path="../pb_data/types.d.ts" />
migrate((app) => {
    const users = app.findCollectionByNameOrId("users");

    let conversations;
    try {
        conversations = app.findCollectionByNameOrId("conversations");
    } catch (_) {
        conversations = new Collection({
            name: "conversations",
            type: "base",
            listRule: '@request.auth.id != "" && (participant_a = @request.auth.id || participant_b = @request.auth.id)',
            viewRule: '@request.auth.id != "" && (participant_a = @request.auth.id || participant_b = @request.auth.id)',
            createRule: '@request.auth.id != "" && (participant_a = @request.auth.id || participant_b = @request.auth.id) && participant_a != participant_b',
            updateRule: '@request.auth.id != "" && (participant_a = @request.auth.id || participant_b = @request.auth.id)',
            deleteRule: null,
            fields: [
                { name: "participant_a", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "participant_b", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "last_message", type: "text", max: 500 },
                { name: "last_message_at", type: "text", max: 40 },
                { name: "last_sender", type: "relation", collectionId: users.id, maxSelect: 1 },
                { name: "a_unread", type: "number", min: 0 },
                { name: "b_unread", type: "number", min: 0 },
                { name: "a_typing_at", type: "text", max: 40 },
                { name: "b_typing_at", type: "text", max: 40 },
                { name: "created", type: "autodate", onCreate: true, onUpdate: false },
                { name: "updated", type: "autodate", onCreate: true, onUpdate: true },
            ],
            indexes: [
                "CREATE UNIQUE INDEX idx_conversations_pair ON conversations (participant_a, participant_b)",
            ],
        });
        app.save(conversations);
    }

    try {
        app.findCollectionByNameOrId("messages");
    } catch (_) {
        const messages = new Collection({
            name: "messages",
            type: "base",
            listRule: '@request.auth.id != "" && (conversation.participant_a = @request.auth.id || conversation.participant_b = @request.auth.id)',
            viewRule: '@request.auth.id != "" && (conversation.participant_a = @request.auth.id || conversation.participant_b = @request.auth.id)',
            createRule: '@request.auth.id != "" && sender = @request.auth.id && (conversation.participant_a = @request.auth.id || conversation.participant_b = @request.auth.id)',
            updateRule: '@request.auth.id != "" && (conversation.participant_a = @request.auth.id || conversation.participant_b = @request.auth.id)',
            deleteRule: null,
            fields: [
                { name: "conversation", type: "relation", collectionId: conversations.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "sender", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "client_msg_id", type: "text", required: true, max: 64 },
                { name: "body", type: "text", max: 4000 },
                { name: "attachment", type: "file", maxSelect: 1, maxSize: 5242880, mimeTypes: ["image/jpeg", "image/png", "image/webp", "image/gif"] },
                { name: "status", type: "select", required: true, maxSelect: 1, values: ["sent", "delivered", "read"] },
                { name: "delivered_at", type: "text", max: 40 },
                { name: "read_at", type: "text", max: 40 },
                { name: "created", type: "autodate", onCreate: true, onUpdate: false },
                { name: "updated", type: "autodate", onCreate: true, onUpdate: true },
            ],
            indexes: [
                "CREATE INDEX idx_messages_conv_created ON messages (conversation, created)",
                "CREATE UNIQUE INDEX idx_messages_client_id ON messages (conversation, sender, client_msg_id)",
            ],
        });
        app.save(messages);
        messages.fields.add(new Field({ name: "reply_to", type: "relation", collectionId: messages.id, maxSelect: 1 }));
        app.save(messages);
    }

    try {
        app.findCollectionByNameOrId("user_blocks");
    } catch (_) {
        const blocks = new Collection({
            name: "user_blocks",
            type: "base",
            listRule: "blocker = @request.auth.id",
            viewRule: "blocker = @request.auth.id",
            createRule: '@request.auth.id != "" && blocker = @request.auth.id && blocker != blocked',
            updateRule: null,
            deleteRule: "blocker = @request.auth.id",
            fields: [
                { name: "blocker", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "blocked", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "created", type: "autodate", onCreate: true, onUpdate: false },
            ],
            indexes: [
                "CREATE UNIQUE INDEX idx_user_blocks_pair ON user_blocks (blocker, blocked)",
            ],
        });
        app.save(blocks);
    }

    try {
        app.findCollectionByNameOrId("user_reports");
    } catch (_) {
        const reports = new Collection({
            name: "user_reports",
            type: "base",
            listRule: "reporter = @request.auth.id",
            viewRule: "reporter = @request.auth.id",
            createRule: '@request.auth.id != "" && reporter = @request.auth.id',
            updateRule: null,
            deleteRule: null,
            fields: [
                { name: "reporter", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "reported_user", type: "relation", collectionId: users.id, cascadeDelete: true, maxSelect: 1, required: true },
                { name: "conversation", type: "relation", collectionId: conversations.id, maxSelect: 1 },
                { name: "reason", type: "select", required: true, maxSelect: 1, values: ["Spam", "Harassment", "Scam / Fraud", "Inappropriate content", "Other"] },
                { name: "details", type: "text", max: 1000 },
                { name: "created", type: "autodate", onCreate: true, onUpdate: false },
            ],
        });
        app.save(reports);
    }
}, (app) => {
    for (const name of ["user_reports", "user_blocks", "messages", "conversations"]) {
        try {
            app.delete(app.findCollectionByNameOrId(name));
        } catch (_) {}
    }
});

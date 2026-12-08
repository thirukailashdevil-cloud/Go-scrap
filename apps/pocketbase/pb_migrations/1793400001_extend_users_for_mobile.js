/// <reference path="../pb_data/types.d.ts" />
migrate((app) => {
    const users = app.findCollectionByNameOrId("users");

    users.listRule = '@request.auth.id != ""';
    users.viewRule = '@request.auth.id != ""';
    users.createRule = "";
    users.updateRule = "id = @request.auth.id";
    users.deleteRule = "id = @request.auth.id";

    const avatarField = users.fields.getByName("avatar");
    if (avatarField && (!avatarField.maxSize || avatarField.maxSize === 0)) {
        avatarField.maxSize = 5242880;
    }

    const extraFields = [
        { name: "phone", type: "text", max: 30 },
        { name: "address", type: "text", max: 500 },
        { name: "city", type: "text", max: 120 },
        { name: "fcm_token", type: "text", max: 512, hidden: true },
        { name: "is_online", type: "bool" },
        { name: "last_seen", type: "text", max: 40 },
    ];

    for (const def of extraFields) {
        if (!users.fields.getByName(def.name)) {
            users.fields.add(new Field(def));
        }
    }

    app.save(users);
}, (app) => {
    const users = app.findCollectionByNameOrId("users");
    users.listRule = "id = @request.auth.id";
    users.viewRule = "id = @request.auth.id";
    for (const name of ["phone", "address", "city", "fcm_token", "is_online", "last_seen"]) {
        users.fields.removeByName(name);
    }
    app.save(users);
});

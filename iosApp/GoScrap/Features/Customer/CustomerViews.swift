import SwiftUI
import GoScrapShared

struct CustomerRootTabView: View {
    var body: some View {
        TabView {
            CustomerHomeView()
                .tabItem { Label("Home", systemImage: "house") }
            CustomerMaterialsView()
                .tabItem { Label("Materials", systemImage: "arrow.3.trianglepath") }
            CustomerPickupsView()
                .tabItem { Label("Pickups", systemImage: "shippingbox") }
            ChatInboxView()
                .tabItem { Label("Chat", systemImage: "bubble.left.and.bubble.right") }
            ProfileView()
                .tabItem { Label("Profile", systemImage: "person") }
        }
        .tint(GoScrapTheme.ecoGreen)
    }
}

struct CustomerHomeView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var pickups: [PickupDto] = []
    @State private var notifications: [NotificationDto] = []
    @State private var showNotifications = false

    private var unreadNotifs: Int { notifications.filter { !$0.isRead }.count }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Hello, \(appState.session.fullName.isEmpty ? "Member" : appState.session.fullName)")
                            .font(.title2.weight(.bold))
                        Text("ID: \(appState.session.goScrapId)")
                            .font(.caption.monospaced())
                            .foregroundColor(GoScrapTheme.ecoGreen)
                        Text("Recent pickups: \(pickups.count) · Unread notifications: \(unreadNotifs)")
                            .font(.footnote)
                            .foregroundColor(.secondary)
                    }
                    .padding(.vertical, 4)
                }
                Section("Recent Pickups") {
                    if pickups.isEmpty {
                        Text("No pickup requests yet.").foregroundColor(.secondary)
                    } else {
                        ForEach(pickups.prefix(5), id: \.id) { pickup in
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(pickup.pickupCode).font(.headline)
                                    Text("\(pickup.citySnapshot) · \(pickup.timeWindowLabel)")
                                        .font(.caption).foregroundColor(.secondary)
                                }
                                Spacer()
                                StatusPillView(label: pickup.status, color: GoScrapTheme.statusColor(for: pickup.status))
                            }
                        }
                    }
                }
            }
            .navigationTitle("GoScrap")
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button { showNotifications = true } label: {
                        Image(systemName: unreadNotifs > 0 ? "bell.badge.fill" : "bell")
                            .foregroundColor(GoScrapTheme.ecoGreen)
                    }
                }
            }
            .sheet(isPresented: $showNotifications) {
                NotificationsSheet(notifications: notifications) {
                    Task { await load() }
                }
            }
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func load() async {
        pickups = (try? await appState.sdk.pickups.myPickups()) ?? []
        notifications = (try? await appState.sdk.notifications.list()) ?? []
    }
}

struct NotificationsSheet: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @Environment(\.dismiss) private var dismiss
    let notifications: [NotificationDto]
    let onUpdated: () -> Void

    var body: some View {
        NavigationStack {
            List {
                if notifications.isEmpty {
                    Text("No notifications yet.").foregroundColor(.secondary)
                } else {
                    ForEach(notifications, id: \.id) { notif in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(notif.title).font(.headline)
                                Spacer()
                                if !notif.isRead {
                                    Circle().fill(GoScrapTheme.ecoGreen).frame(width: 8, height: 8)
                                }
                            }
                            Text(notif.body).font(.footnote).foregroundColor(.secondary)
                        }
                        .padding(.vertical, 2)
                        .onTapGesture {
                            Task {
                                _ = try? await appState.sdk.notifications.markRead(id: notif.id)
                                onUpdated()
                            }
                        }
                    }
                }
            }
            .navigationTitle("Notifications")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                ToolbarItem(placement: .primaryAction) {
                    Button("Mark All Read") {
                        Task {
                            _ = try? await appState.sdk.notifications.markAllRead()
                            onUpdated()
                        }
                    }
                }
            }
        }
    }
}

struct CustomerMaterialsView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var materials: [MaterialDto] = []

    var body: some View {
        NavigationStack {
            List(materials, id: \.id) { mat in
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(mat.name).font(.headline)
                        Text(mat.shortNote).font(.caption).foregroundColor(.secondary)
                    }
                    Spacer()
                    Text("₹\(String(format: "%.0f", mat.baseRatePerUnit))/\(mat.unit)")
                        .font(.subheadline.weight(.bold))
                        .foregroundColor(GoScrapTheme.ecoGreen)
                }
            }
            .navigationTitle("Scrap Rates")
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func load() async {
        materials = (try? await appState.sdk.catalog.materials(all: false)) ?? []
    }
}

struct CustomerPickupsView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var pickups: [PickupDto] = []
    @State private var showNewSheet = false

    var body: some View {
        NavigationStack {
            List {
                if pickups.isEmpty {
                    Text("No pickups scheduled yet.").foregroundColor(.secondary)
                } else {
                    ForEach(pickups, id: \.id) { p in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(p.pickupCode).font(.headline)
                                Spacer()
                                StatusPillView(label: p.status, color: GoScrapTheme.statusColor(for: p.status))
                            }
                            Text("\(p.addressSnapshot), \(p.citySnapshot) - \(p.pincodeSnapshot)")
                                .font(.footnote).foregroundColor(.secondary)
                            Text("Est: \(String(format: "%.1f", p.estimatedTotalWeightKg)) kg · \(p.timeWindowLabel)")
                                .font(.caption)
                                .foregroundColor(GoScrapTheme.ecoGreen)
                            if p.status != "COMPLETED" && p.status != "CANCELLED" {
                                Button("Cancel Pickup", role: .destructive) {
                                    Task {
                                        _ = try? await appState.sdk.pickups.cancel(pickupId: p.id, reason: "Cancelled by customer")
                                        await load()
                                    }
                                }
                                .font(.caption)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle("My Pickups")
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button { showNewSheet = true } label: { Image(systemName: "plus") }
                }
            }
            .sheet(isPresented: $showNewSheet) {
                NewPickupSheet { Task { await load() } }
            }
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func load() async {
        pickups = (try? await appState.sdk.pickups.myPickups()) ?? []
    }
}

struct NewPickupSheet: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @Environment(\.dismiss) private var dismiss
    let onCreated: () -> Void

    @State private var materials: [MaterialDto] = []
    @State private var slots: [PickupSlotDto] = []
    @State private var selectedMaterialId = ""
    @State private var selectedSlotId = ""
    @State private var weightText = "5"
    @State private var address = ""
    @State private var city = "Chennai"
    @State private var pincode = "600021"
    @State private var errorMsg: String?

    var body: some View {
        NavigationStack {
            Form {
                Section("Material & Weight") {
                    Picker("Material", selection: $selectedMaterialId) {
                        ForEach(materials, id: \.id) { m in Text(m.name).tag(m.id) }
                    }
                    TextField("Estimated weight (kg)", text: $weightText).keyboardType(.decimalPad)
                }
                Section("Address & Slot") {
                    TextField("Doorstep address", text: $address)
                    TextField("City", text: $city)
                    TextField("Pincode", text: $pincode).keyboardType(.numberPad)
                    Picker("Time slot", selection: $selectedSlotId) {
                        ForEach(slots, id: \.id) { s in Text(s.label).tag(s.id) }
                    }
                }
                if let errorMsg { Section { Text(errorMsg).foregroundColor(GoScrapTheme.errorCoral) } }
                Section {
                    Button("Request Pickup") { Task { await submit() } }
                        .foregroundColor(GoScrapTheme.ecoGreen)
                }
            }
            .navigationTitle("Schedule Pickup")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .task {
                materials = (try? await appState.sdk.catalog.materials(all: false)) ?? []
                slots = (try? await appState.sdk.catalog.slots()) ?? []
                selectedMaterialId = materials.first?.id ?? ""
                selectedSlotId = slots.first?.id ?? ""
            }
        }
    }

    private func submit() async {
        guard let weight = Double(weightText), weight > 0, !selectedMaterialId.isEmpty, !address.isEmpty else {
            errorMsg = "Select a material, enter valid weight, and enter your address."
            return
        }
        let iso = ISO8601DateFormatter().string(from: Date().addingTimeInterval(86_400))
        let req = CreatePickupRequestDto(
            addressId: nil,
            addressSnapshot: address,
            citySnapshot: city,
            pincodeSnapshot: pincode,
            slotId: selectedSlotId.isEmpty ? nil : selectedSlotId,
            timeWindowLabel: slots.first(where: { $0.id == selectedSlotId })?.label,
            scheduledDate: iso,
            customerNotes: nil,
            items: [PickupItemRequestDto(materialId: selectedMaterialId, estimatedWeightKg: weight, notes: nil)]
        )
        do {
            _ = try await appState.sdk.pickups.createPickup(request: req)
            onCreated()
            dismiss()
        } catch {
            errorMsg = appState.extractError(error).message
        }
    }
}

import SwiftUI
import GoScrapShared

struct AgentRootTabView: View {
    var body: some View {
        TabView {
            AgentJobsView()
                .tabItem { Label("Jobs", systemImage: "shippingbox.fill") }
            ChatInboxView()
                .tabItem { Label("Chat", systemImage: "bubble.left.and.bubble.right") }
            ProfileView()
                .tabItem { Label("Profile", systemImage: "person") }
        }
        .tint(GoScrapTheme.ecoGreen)
    }
}

struct AgentJobsView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var pickups: [PickupDto] = []
    @State private var filter = "ALL"
    @State private var errorMsg: String?

    private var filtered: [PickupDto] {
        switch filter {
        case "PENDING": return pickups.filter { $0.status == "ASSIGNED" }
        case "ACCEPTED": return pickups.filter { $0.status == "ACCEPTED" }
        case "IN_PROGRESS": return pickups.filter { $0.status == "IN_PROGRESS" || $0.status == "VERIFIED" }
        case "COMPLETED": return pickups.filter { $0.status == "COMPLETED" }
        default: return pickups
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack {
                        VStack(alignment: .leading) {
                            Text(appState.session.fullName).font(.headline)
                            Text("ID: \(appState.session.goScrapId)").font(.caption.monospaced()).foregroundColor(.secondary)
                        }
                        Spacer()
                        StatusPillView(label: "ACTIVE", color: GoScrapTheme.ecoGreen)
                    }
                    HStack {
                        statTile("Assigned", pickups.count, .primary)
                        statTile("Pending", pickups.filter { $0.status == "ASSIGNED" }.count, GoScrapTheme.warningAmber)
                        statTile("Completed", pickups.filter { $0.status == "COMPLETED" }.count, GoScrapTheme.ecoGreen)
                    }
                }
                Section {
                    Picker("Filter", selection: $filter) {
                        Text("All").tag("ALL")
                        Text("Pending").tag("PENDING")
                        Text("Accepted").tag("ACCEPTED")
                        Text("Active").tag("IN_PROGRESS")
                        Text("Done").tag("COMPLETED")
                    }
                    .pickerStyle(.segmented)
                }
                if let errorMsg {
                    Section { Text(errorMsg).foregroundColor(GoScrapTheme.errorCoral) }
                }
                Section("Assigned Pickups") {
                    if filtered.isEmpty {
                        Text("No pickups in this category.").foregroundColor(.secondary)
                    } else {
                        ForEach(filtered, id: \.id) { pickup in
                            VStack(alignment: .leading, spacing: 8) {
                                HStack {
                                    Text(pickup.pickupCode).font(.headline)
                                    Spacer()
                                    StatusPillView(label: pickup.status, color: GoScrapTheme.statusColor(for: pickup.status))
                                }
                                Text("\(pickup.addressSnapshot), \(pickup.citySnapshot)")
                                    .font(.footnote).foregroundColor(.secondary)
                                HStack {
                                    if pickup.status == "ASSIGNED" {
                                        Button("Accept") { Task { await act { try await appState.sdk.pickups.accept(pickupId: pickup.id) } } }
                                            .buttonStyle(.borderedProminent).tint(GoScrapTheme.ecoGreen)
                                    } else if pickup.status == "ACCEPTED" {
                                        Button("Start") { Task { await act { try await appState.sdk.pickups.start(pickupId: pickup.id) } } }
                                            .buttonStyle(.borderedProminent).tint(GoScrapTheme.ecoGreen)
                                    } else if pickup.status == "IN_PROGRESS" || pickup.status == "VERIFIED" {
                                        Button("Complete") { Task { await act { try await appState.sdk.pickups.complete(pickupId: pickup.id) } } }
                                            .buttonStyle(.borderedProminent).tint(GoScrapTheme.ecoGreen)
                                    }
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
            }
            .navigationTitle("Agent Jobs")
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func statTile(_ title: String, _ count: Int, _ color: Color) -> some View {
        VStack {
            Text("\(count)").font(.title3.weight(.bold)).foregroundColor(color)
            Text(title).font(.caption2).foregroundColor(.secondary)
        }
        .frame(maxWidth: .infinity)
    }

    private func load() async {
        do {
            pickups = try await appState.sdk.pickups.assignedPickups(status: nil)
            errorMsg = nil
        } catch {
            errorMsg = appState.extractError(error).message
        }
    }

    private func act(_ block: () async throws -> PickupDto) async {
        do {
            _ = try await block()
            await load()
        } catch {
            errorMsg = appState.extractError(error).message
        }
    }
}

import SwiftUI
import GoScrapShared

struct AdminRootTabView: View {
    var body: some View {
        TabView {
            AdminDashboardView()
                .tabItem { Label("Overview", systemImage: "chart.bar.fill") }
            AdminPickupsView()
                .tabItem { Label("Pickups", systemImage: "list.clipboard") }
            AdminManageView()
                .tabItem { Label("Manage", systemImage: "person.badge.shield.checkmark") }
            ChatInboxView()
                .tabItem { Label("Chat", systemImage: "bubble.left.and.bubble.right") }
            ProfileView()
                .tabItem { Label("Profile", systemImage: "person") }
        }
        .tint(GoScrapTheme.ecoGreen)
    }
}

struct AdminDashboardView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var dashboard: AdminDashboardDto?

    var body: some View {
        NavigationStack {
            List {
                if let d = dashboard {
                    Section("Live Metrics") {
                        metricRow("Total Users", "\(d.totalUsers)", .primary)
                        metricRow("Total Agents", "\(d.totalAgents)", GoScrapTheme.infoBlue)
                        metricRow("Total Pickups", "\(d.totalPickups)", .primary)
                        metricRow("Pending Pickups", "\(d.pendingPickups)", GoScrapTheme.warningAmber)
                        metricRow("Assigned Pickups", "\(d.assignedPickups)", GoScrapTheme.infoBlue)
                        metricRow("Completed Pickups", "\(d.completedPickups)", GoScrapTheme.ecoGreen)
                        metricRow("Pending Agent Apps", "\(d.pendingAgentRequests)", GoScrapTheme.warningAmber)
                        metricRow("Rejected Agent Apps", "\(d.rejectedAgentRequests)", GoScrapTheme.errorCoral)
                    }
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            .navigationTitle("Admin Overview")
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func metricRow(_ label: String, _ value: String, _ color: Color) -> some View {
        HStack {
            Text(label)
            Spacer()
            Text(value).font(.headline).foregroundColor(color)
        }
    }

    private func load() async {
        dashboard = try? await appState.sdk.admin.dashboard()
    }
}

struct AdminPickupsView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var pickups: [PickupDto] = []
    @State private var agents: [AgentSummaryDto] = []

    var body: some View {
        NavigationStack {
            List(pickups, id: \.id) { pickup in
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text(pickup.pickupCode).font(.headline)
                        Spacer()
                        StatusPillView(label: pickup.status, color: GoScrapTheme.statusColor(for: pickup.status))
                    }
                    Text("\(pickup.addressSnapshot), \(pickup.citySnapshot)").font(.caption).foregroundColor(.secondary)
                    if let assigned = pickup.assignedAgent?.fullName {
                        Text("Agent: \(assigned)").font(.caption).foregroundColor(GoScrapTheme.infoBlue)
                    }
                }
            }
            .navigationTitle("All Pickups")
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func load() async {
        pickups = (try? await appState.sdk.pickups.allPickups(status: nil)) ?? []
        agents = (try? await appState.sdk.admin.agentsSummary()) ?? []
    }
}

struct AdminManageView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var requests: [AgentRegistrationRequestDto] = []
    @State private var agents: [AgentSummaryDto] = []
    @State private var users: [UserDto] = []

    var body: some View {
        NavigationStack {
            List {
                Section("Pending Agent Requests (\(requests.filter { $0.status == "PENDING" }.count))") {
                    ForEach(requests, id: \.id) { req in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(req.fullName).font(.headline)
                                Spacer()
                                StatusPillView(label: req.status, color: GoScrapTheme.statusColor(for: req.status))
                            }
                            Text("\(req.email) · \(req.phone)").font(.caption).foregroundColor(.secondary)
                            if let masked = req.aadhaarMasked {
                                Text("Aadhaar: \(masked)").font(.caption2)
                            }
                            if req.status == "PENDING" {
                                Button("Approve Agent") {
                                    Task {
                                        _ = try? await appState.sdk.admin.approveAgentRequest(requestId: req.id)
                                        await load()
                                    }
                                }
                                .buttonStyle(.borderedProminent)
                                .tint(GoScrapTheme.ecoGreen)
                            }
                        }
                    }
                }
                Section("Agents (\(agents.count))") {
                    ForEach(agents, id: \.id) { ag in
                        HStack {
                            VStack(alignment: .leading) {
                                Text(ag.fullName).font(.headline)
                                Text("Active: \(ag.activeWorkload) · Done: \(ag.completed)").font(.caption).foregroundColor(.secondary)
                            }
                            Spacer()
                            StatusPillView(label: ag.isActive ? "ACTIVE" : "SUSPENDED", color: ag.isActive ? GoScrapTheme.ecoGreen : GoScrapTheme.errorCoral)
                        }
                    }
                }
                Section("Users (\(users.count))") {
                    ForEach(users, id: \.id) { u in
                        HStack {
                            VStack(alignment: .leading) {
                                Text(u.fullName)
                                Text("\(u.role) · \(u.email)").font(.caption).foregroundColor(.secondary)
                            }
                            Spacer()
                            StatusPillView(label: u.isActive ? "ACTIVE" : "SUSPENDED", color: u.isActive ? GoScrapTheme.ecoGreen : GoScrapTheme.errorCoral)
                        }
                    }
                }
            }
            .navigationTitle("Manage")
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func load() async {
        requests = (try? await appState.sdk.admin.agentRequests(status: nil)) ?? []
        agents = (try? await appState.sdk.admin.agentsSummary()) ?? []
        users = (try? await appState.sdk.admin.users(role: nil, query: nil)) ?? []
    }
}

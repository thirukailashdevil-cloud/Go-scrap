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
    @State private var assignTarget: PickupDto?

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
                    if pickup.status != "COMPLETED" && pickup.status != "CANCELLED" {
                        Button(pickup.assignedAgentId == nil ? "Assign Agent" : "Reassign Agent") {
                            assignTarget = pickup
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundColor(GoScrapTheme.ecoGreen)
                    }
                }
            }
            .navigationTitle("All Pickups")
            .sheet(item: Binding(
                get: { assignTarget.map { IdentifiablePickup(dto: $0) } },
                set: { assignTarget = $0?.dto }
            )) { wrapper in
                NavigationStack {
                    List(agents.filter { $0.isActive }, id: \.id) { agent in
                        Button {
                            Task {
                                _ = try? await appState.sdk.pickups.assign(
                                    pickupId: wrapper.dto.id,
                                    agentId: agent.id,
                                    note: nil
                                )
                                assignTarget = nil
                                await load()
                            }
                        } label: {
                            VStack(alignment: .leading) {
                                Text(agent.fullName).font(.headline).foregroundColor(.primary)
                                Text("Active: \(agent.activeWorkload) · Done: \(agent.completed)")
                                    .font(.caption).foregroundColor(.secondary)
                            }
                        }
                    }
                    .navigationTitle("Select Agent")
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { assignTarget = nil } } }
                }
            }
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func load() async {
        pickups = (try? await appState.sdk.pickups.allPickups(status: nil)) ?? []
        agents = (try? await appState.sdk.admin.agentsSummary()) ?? []
    }
}

private struct IdentifiablePickup: Identifiable {
    let dto: PickupDto
    var id: String { dto.id }
}

struct AdminManageView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var requests: [AgentRegistrationRequestDto] = []
    @State private var agents: [AgentSummaryDto] = []
    @State private var users: [UserDto] = []
    @State private var rejectTarget: AgentRegistrationRequestDto?
    @State private var rejectReason = ""
    @State private var correctionTarget: AgentRegistrationRequestDto?
    @State private var correctionNotes = ""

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
                            if req.status == "PENDING" || req.status == "SUBMITTED" || req.status == "UNDER_REVIEW" {
                                HStack {
                                    Button("Approve") {
                                        Task {
                                            _ = try? await appState.sdk.admin.approveAgentRequest(requestId: req.id)
                                            await load()
                                        }
                                    }
                                    .buttonStyle(.borderedProminent)
                                    .tint(GoScrapTheme.ecoGreen)
                                    Button("Fix") { correctionNotes = ""; correctionTarget = req }
                                        .buttonStyle(.bordered)
                                        .tint(GoScrapTheme.warningAmber)
                                    Button("Reject") { rejectReason = ""; rejectTarget = req }
                                        .buttonStyle(.bordered)
                                        .tint(GoScrapTheme.errorCoral)
                                }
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
                            Toggle("", isOn: Binding(
                                get: { ag.isActive },
                                set: { next in
                                    Task {
                                        _ = try? await appState.sdk.admin.updateUserStatus(userId: ag.id, isActive: next)
                                        await load()
                                    }
                                }
                            ))
                            .labelsHidden()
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
                            Toggle("", isOn: Binding(
                                get: { u.isActive },
                                set: { next in
                                    Task {
                                        _ = try? await appState.sdk.admin.updateUserStatus(userId: u.id, isActive: next)
                                        await load()
                                    }
                                }
                            ))
                            .labelsHidden()
                        }
                    }
                }
            }
            .navigationTitle("Manage")
            .alert("Reject Agent Request", isPresented: Binding(
                get: { rejectTarget != nil },
                set: { if !$0 { rejectTarget = nil } }
            )) {
                TextField("Rejection reason (required)", text: $rejectReason)
                Button("Reject", role: .destructive) {
                    if let target = rejectTarget, rejectReason.trimmingCharacters(in: .whitespaces).count >= 3 {
                        Task {
                            _ = try? await appState.sdk.admin.rejectAgentRequest(requestId: target.id, reason: rejectReason)
                            await load()
                        }
                    }
                }
                Button("Cancel", role: .cancel) {}
            }
            .alert("Request Corrections", isPresented: Binding(
                get: { correctionTarget != nil },
                set: { if !$0 { correctionTarget = nil } }
            )) {
                TextField("Correction instructions", text: $correctionNotes)
                Button("Send") {
                    if let target = correctionTarget, correctionNotes.trimmingCharacters(in: .whitespaces).count >= 3 {
                        Task {
                            _ = try? await appState.sdk.admin.requestAgentCorrection(requestId: target.id, notes: correctionNotes)
                            await load()
                        }
                    }
                }
                Button("Cancel", role: .cancel) {}
            }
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

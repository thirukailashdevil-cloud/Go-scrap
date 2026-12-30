import SwiftUI
import GoScrapShared

struct ChatInboxView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var conversations: [ChatConversationDto] = []

    var body: some View {
        NavigationStack {
            List {
                if conversations.isEmpty {
                    Text("No conversations yet.").foregroundColor(.secondary)
                } else {
                    ForEach(conversations, id: \.id) { conv in
                        NavigationLink(destination: ChatDetailView(conversationId: conv.id, title: conv.title ?? "Chat")) {
                            HStack {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(conv.title ?? "Conversation").font(.headline)
                                    Text(conv.lastMessage?.body ?? "").font(.caption).foregroundColor(.secondary).lineLimit(1)
                                }
                                Spacer()
                                if conv.unreadCount > 0 {
                                    Text("\(conv.unreadCount)")
                                        .font(.caption2.weight(.bold))
                                        .foregroundColor(.white)
                                        .padding(6)
                                        .background(GoScrapTheme.ecoGreen)
                                        .clipShape(Circle())
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Chat")
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func load() async {
        conversations = (try? await appState.sdk.chat.conversations()) ?? []
    }
}

struct ChatDetailView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    let conversationId: String
    let title: String
    @State private var messages: [ChatMessageDto] = []
    @State private var draft = ""

    var body: some View {
        VStack {
            List(messages, id: \.id) { msg in
                let isMine = msg.senderId == appState.session.userId
                HStack {
                    if isMine { Spacer() }
                    VStack(alignment: isMine ? .trailing : .leading, spacing: 2) {
                        Text(msg.body)
                            .padding(10)
                            .background(isMine ? GoScrapTheme.ecoGreenMutedBg : Color(.secondarySystemBackground))
                            .foregroundColor(.primary)
                            .cornerRadius(12)
                    }
                    if !isMine { Spacer() }
                }
                .listRowSeparator(.hidden)
            }
            .listStyle(.plain)

            HStack {
                TextField("Type a message…", text: $draft)
                    .padding(10)
                    .background(Color(.secondarySystemBackground))
                    .cornerRadius(20)
                Button {
                    Task { await send() }
                } label: {
                    Image(systemName: "paperplane.fill")
                        .foregroundColor(.white)
                        .padding(10)
                        .background(GoScrapTheme.ecoGreen)
                        .clipShape(Circle())
                }
                .disabled(draft.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .padding()
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
    }

    private func load() async {
        messages = (try? await appState.sdk.chat.messages(conversationId: conversationId, limit: 50)) ?? []
        _ = try? await appState.sdk.chat.markRead(conversationId: conversationId)
    }

    private func send() async {
        let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        draft = ""
        _ = try? await appState.sdk.chat.sendMessage(conversationId: conversationId, body: text)
        await load()
    }
}

struct ProfileView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var fullName = ""
    @State private var phone = ""
    @State private var statusMsg: String?

    var body: some View {
        NavigationStack {
            Form {
                Section("Account") {
                    LabeledContent("GoScrap ID", value: appState.session.goScrapId)
                    LabeledContent("Email", value: appState.session.email)
                    LabeledContent("Role", value: appState.session.role.label)
                }
                Section("Edit Profile") {
                    TextField("Full name", text: $fullName)
                    TextField("Phone", text: $phone).keyboardType(.phonePad)
                    Button("Save Profile") {
                        Task {
                            if let updated = try? await appState.sdk.auth.updateProfile(fullName: fullName, phone: phone) {
                                appState.session = AuthSession.Companion.shared.from(
                                    accessToken: appState.session.accessToken,
                                    refreshToken: appState.session.refreshToken,
                                    user: updated
                                )
                                statusMsg = "Profile updated."
                            }
                        }
                    }
                    .foregroundColor(GoScrapTheme.ecoGreen)
                    if let statusMsg { Text(statusMsg).font(.footnote).foregroundColor(GoScrapTheme.ecoGreen) }
                }
                Section("Appearance") {
                    Toggle("Dark Mode", isOn: $appState.darkModeEnabled)
                }
                Section {
                    Button("Sign Out", role: .destructive) {
                        Task { await appState.logout() }
                    }
                }
            }
            .navigationTitle("Profile")
            .onAppear {
                fullName = appState.session.fullName
                phone = appState.session.phone
            }
        }
    }
}

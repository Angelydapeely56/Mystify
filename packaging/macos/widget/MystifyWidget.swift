import SwiftUI
import WidgetKit

struct NowPlayingSnapshot: Codable {
    let title: String
    let artist: String
    let isPlaying: Bool
    let updatedAt: Double?

    static let idle = NowPlayingSnapshot(
        title: "Mystify",
        artist: "Nothing playing",
        isPlaying: false,
        updatedAt: nil
    )
}

enum SnapshotStore {
    static let appGroupId = "group.io.github.angelydapeely56.mystify"
    static let fileName = "now-playing.json"

    static func load() -> NowPlayingSnapshot {
        guard let container = FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: appGroupId) else {
            return .idle
        }
        let url = container.appendingPathComponent(fileName)
        guard let data = try? Data(contentsOf: url),
              data.count <= 32_768,
              let decoded = try? JSONDecoder().decode(NowPlayingSnapshot.self, from: data) else {
            return .idle
        }
        return decoded
    }
}

struct MystifyEntry: TimelineEntry {
    let date: Date
    let snapshot: NowPlayingSnapshot
}

struct MystifyProvider: TimelineProvider {
    func placeholder(in context: Context) -> MystifyEntry {
        MystifyEntry(date: Date(), snapshot: .idle)
    }

    func getSnapshot(in context: Context, completion: @escaping (MystifyEntry) -> Void) {
        completion(MystifyEntry(date: Date(), snapshot: SnapshotStore.load()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<MystifyEntry>) -> Void) {
        let entry = MystifyEntry(date: Date(), snapshot: SnapshotStore.load())
        let refresh = Calendar.current.date(byAdding: .minute, value: 15, to: Date())
            ?? Date().addingTimeInterval(900)
        completion(Timeline(entries: [entry], policy: .after(refresh)))
    }
}

struct MystifyWidgetView: View {
    let entry: MystifyEntry
    @Environment(\.widgetFamily) private var family

    private var accent: Color {
        Color(red: 0.118, green: 0.843, blue: 0.376)
    }

    var body: some View {
        let content = HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [Color(red: 0.286, green: 0.208, blue: 0.408), Color(red: 0.063, green: 0.059, blue: 0.153)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                Image(systemName: entry.snapshot.isPlaying ? "waveform" : "music.note")
                    .font(.system(size: family == .systemSmall ? 18 : 22, weight: .semibold))
                    .foregroundColor(accent)
            }
            .frame(width: family == .systemSmall ? 40 : 56, height: family == .systemSmall ? 40 : 56)

            VStack(alignment: .leading, spacing: 3) {
                Text(entry.snapshot.title)
                    .font(family == .systemSmall ? .subheadline.weight(.semibold) : .headline)
                    .foregroundColor(.white)
                    .lineLimit(1)
                Text(entry.snapshot.artist)
                    .font(.caption)
                    .foregroundColor(Color.white.opacity(0.72))
                    .lineLimit(1)
                if family != .systemSmall {
                    Text(entry.snapshot.isPlaying ? "Playing" : "Paused")
                        .font(.caption2.weight(.semibold))
                        .foregroundColor(accent)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(family == .systemSmall ? 12 : 16)
        .widgetURL(URL(string: "mystify://open"))

        if #available(macOS 14.0, *) {
            content.containerBackground(for: .widget) {
                LinearGradient(
                    colors: [Color(red: 0.133, green: 0.110, blue: 0.247), Color(red: 0.063, green: 0.059, blue: 0.153)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
            }
        } else {
            content.background(
                LinearGradient(
                    colors: [Color(red: 0.133, green: 0.110, blue: 0.247), Color(red: 0.063, green: 0.059, blue: 0.153)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
            )
        }
    }
}

@main
struct MystifyWidgetBundle: WidgetBundle {
    var body: some Widget {
        MystifyNowPlayingWidget()
    }
}

struct MystifyNowPlayingWidget: Widget {
    let kind: String = "io.github.angelydapeely56.mystify.now-playing"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: MystifyProvider()) { entry in
            MystifyWidgetView(entry: entry)
        }
        .configurationDisplayName("Mystify")
        .description("Shows the track currently playing in Mystify.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

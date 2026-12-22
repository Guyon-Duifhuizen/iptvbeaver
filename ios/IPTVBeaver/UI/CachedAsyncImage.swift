import SwiftUI
import UIKit

final class ImageMemoryCache {
    static let shared = ImageMemoryCache()
    private let cache: NSCache<NSString, UIImage> = {
        let c = NSCache<NSString, UIImage>()
        c.countLimit = 400
        c.totalCostLimit = 40 * 1024 * 1024
        return c
    }()

    func image(for url: String) -> UIImage? {
        cache.object(forKey: url as NSString)
    }

    func setImage(_ image: UIImage, for url: String) {
        let cost = Int(image.size.width * image.size.height * image.scale * image.scale * 4)
        cache.setObject(image, forKey: url as NSString, cost: max(cost, 1))
    }
}

struct CachedLogoView: View {
    let urlString: String
    let isPlaying: Bool

    @State private var loadedImage: UIImage? = nil
    @State private var attemptedUrl: String = ""

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .fill(isPlaying ? BeaverTheme.primaryContainer : BeaverTheme.surfaceContainerLowest)

            if let image = loadedImage {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .padding(4)
            } else {
                Image(systemName: isPlaying ? "play.fill" : "tv")
                    .font(.system(size: 16, weight: .medium))
                    .foregroundColor(isPlaying ? BeaverTheme.onPrimaryContainer : BeaverTheme.onSurfaceVariant)
            }
        }
        .frame(width: 42, height: 42)
        .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
        .task(id: urlString) {
            await loadIfNeeded()
        }
    }

    private func loadIfNeeded() async {
        let trimmed = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.lowercased().hasPrefix("http"), let url = URL(string: trimmed) else {
            loadedImage = nil
            return
        }
        if let cached = ImageMemoryCache.shared.image(for: trimmed) {
            loadedImage = cached
            return
        }
        if attemptedUrl == trimmed { return }
        attemptedUrl = trimmed
        loadedImage = nil

        var req = URLRequest(url: url)
        req.timeoutInterval = 12
        req.cachePolicy = .returnCacheDataElseLoad

        do {
            let (data, response) = try await URLSession.shared.data(for: req)
            if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
                return
            }
            if let img = UIImage(data: data) {
                ImageMemoryCache.shared.setImage(img, for: trimmed)
                if !Task.isCancelled {
                    loadedImage = img
                }
            }
        } catch {
            // Leave fallback TV icon
        }
    }
}

import PhotosUI
import SwiftUI

/// The account photo: a menu to change or remove it, or a button to add one, as the web's `AvatarPicker.vue`.
struct AvatarPicker: View {
    static let size: CGFloat = 64

    @State private var picking = false
    @State private var item: PhotosPickerItem?
    @State private var cropping: PickedImage?
    @State private var saving = false
    @State private var unreadable = false
    @State private var failed = false

    private let auth = AuthStore.shared
    private let service = UserService()

    var body: some View {
        VStack(spacing: 8) {
            if auth.me?.picture != nil {
                // Catalyst draws a menu label's image as a template, so the photo stays outside the menu there.
                if AppPlatform.isMac { avatar }
                Menu {
                    Button("profilePhoto.change", systemImage: "camera") { picking = true }
                    Button("profilePhoto.remove", systemImage: "trash", role: .destructive, action: remove)
                } label: {
                    VStack(spacing: 8) {
                        if !AppPlatform.isMac { avatar }
                        Text("profilePhoto.edit").font(.footnote)
                    }
                }
                .menuStyle(.button)
                .menuIndicator(.hidden)
            } else {
                Button { picking = true } label: {
                    VStack(spacing: 8) {
                        avatar
                        Text("profilePhoto.add").font(.footnote)
                    }
                }
            }
        }
        .buttonStyle(.borderless)
        .opacity(saving ? 0.5 : 1)
        .disabled(saving || auth.me == nil)
        .photosPicker(isPresented: $picking, selection: $item, matching: .images)
        .onChange(of: item) { _, item in
            guard let item else { return }
            self.item = nil
            Task { await open(item) }
        }
        .sheet(item: $cropping) { picked in
            AvatarCropSheet(image: picked.image, onUse: upload)
        }
        .task {
            #if DEBUG
            if let path = LaunchOptions.avatarCrop, let image = UIImage(contentsOfFile: path) {
                cropping = PickedImage(image: AvatarImage.upright(image))
            }
            #endif
        }
        .alert("profilePhoto.unreadable", isPresented: $unreadable) {}
        .alert("profilePhoto.saveFailed", isPresented: $failed) {}
    }

    private var avatar: some View {
        Avatar(image: auth.picture, initials: auth.me?.initials ?? "", size: Self.size)
    }

    private func open(_ item: PhotosPickerItem) async {
        guard let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) else {
            unreadable = true
            return
        }
        cropping = PickedImage(image: AvatarImage.upright(image))
    }

    private func upload(_ jpeg: Data) {
        save {
            let url = try await service.uploadAvatar(jpeg: jpeg)
            auth.updatePicture(url, image: UIImage(data: jpeg))
        }
    }

    private func remove() {
        save {
            try await service.deleteAvatar()
            auth.updatePicture(nil, image: nil)
        }
    }

    private func save(_ change: @escaping () async throws -> Void) {
        saving = true
        Task {
            defer { saving = false }
            do { try await change() } catch { failed = true }
        }
    }
}

private struct PickedImage: Identifiable {
    let id = UUID()
    let image: UIImage
}

/// Pan and zoom a photo inside the avatar's square, as the web's `AvatarCropDialog.vue`.
struct AvatarCropSheet: View {
    static let viewport: CGFloat = 256

    let image: UIImage
    let onUse: (Data) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var crop: AvatarCrop
    @State private var panStart: AvatarCrop?
    @State private var pinchStart: AvatarCrop?

    init(image: UIImage, onUse: @escaping (Data) -> Void) {
        self.image = image
        self.onUse = onUse
        _crop = State(initialValue: AvatarCrop.initial(image.size, viewport: Self.viewport))
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 32) {
                photo
                HStack(spacing: 12) {
                    Image(systemName: "minus.magnifyingglass")
                    Slider(value: zoom, in: 1...AvatarCrop.maxZoom) {
                        Text("profilePhoto.zoom")
                    }
                    Image(systemName: "plus.magnifyingglass")
                }
                .foregroundStyle(.secondary)
                .frame(width: Self.viewport)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .navigationTitle("profilePhoto.cropTitle")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("general.cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("profilePhoto.save") {
                        if let jpeg = AvatarImage.jpeg(image, crop: crop, viewport: Self.viewport) { onUse(jpeg) }
                        dismiss()
                    }
                }
            }
        }
    }

    private var photo: some View {
        let scale = AvatarCrop.coverScale(image.size, viewport: Self.viewport) * crop.zoom
        let shape = RoundedRectangle(cornerRadius: Self.viewport * 0.28, style: .continuous)
        return Image(uiImage: image)
            .resizable()
            .frame(width: image.size.width * scale, height: image.size.height * scale)
            .offset(x: crop.x, y: crop.y)
            .frame(width: Self.viewport, height: Self.viewport, alignment: .topLeading)
            .clipShape(shape)
            .overlay(shape.strokeBorder(.separator, lineWidth: 1 / UIScreen.main.scale))
            .contentShape(shape)
            .gesture(pan.simultaneously(with: pinch))
    }

    private var pan: some Gesture {
        DragGesture()
            .onChanged { value in
                let start = panStart ?? crop
                panStart = start
                crop = AvatarCrop(x: start.x + value.translation.width, y: start.y + value.translation.height, zoom: crop.zoom)
                    .clamped(image.size, viewport: Self.viewport)
            }
            .onEnded { _ in panStart = nil }
    }

    private var pinch: some Gesture {
        MagnifyGesture()
            .onChanged { value in
                let start = pinchStart ?? crop
                pinchStart = start
                crop = start.zoomed(to: start.zoom * value.magnification, around: value.startLocation,
                                    image.size, viewport: Self.viewport)
            }
            .onEnded { _ in pinchStart = nil }
    }

    private var zoom: Binding<CGFloat> {
        Binding(
            get: { crop.zoom },
            set: { crop = crop.zoomed(to: $0, around: CGPoint(x: Self.viewport / 2, y: Self.viewport / 2), image.size, viewport: Self.viewport) }
        )
    }
}

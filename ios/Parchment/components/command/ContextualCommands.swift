import SwiftUI

extension View {
    /// Offers `commands` in the palette under `context` while this view is on screen, as `useContextualCommands`.
    func contextualCommands(_ context: String?, _ commands: @escaping () -> [PaletteCommand], id: some Hashable) -> some View {
        modifier(ContextualCommands(context: context, commands: commands, id: AnyHashable(id)))
    }
}

private struct ContextualCommands: ViewModifier {
    let context: String?
    let commands: () -> [PaletteCommand]
    /// Changes whenever the commands do, since closures can't be compared.
    let id: AnyHashable

    @State private var owner = UUID()
    @Environment(CommandStore.self) private var store

    func body(content: Content) -> some View {
        content
            .onAppear(perform: register)
            .onChange(of: Key(context: context, id: id)) { register() }
            .onDisappear { store.clearContextual(owner: owner) }
    }

    private func register() {
        guard let context else { return store.clearContextual(owner: owner) }
        store.setContextual(commands().map { command in
            var command = command
            command.context = context
            return command
        }, owner: owner)
    }

    private struct Key: Equatable {
        let context: String?
        let id: AnyHashable
    }
}

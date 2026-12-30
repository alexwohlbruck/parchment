#if !targetEnvironment(macCatalyst)
import ActivityKit

// ActivityKit's handle is safe across threads but isn't marked Sendable, which newer compilers need to await its update and end.
extension Activity: @retroactive @unchecked Sendable {}
#endif

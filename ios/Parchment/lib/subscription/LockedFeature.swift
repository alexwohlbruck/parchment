import ParchmentKit

/// Apple guideline 3.1.1: the iPhone, iPad, Mac and watch apps never point anyone at a purchase made outside the App
/// Store. A locked feature names the plan that has it and nothing more: no link, no price, no "Upgrade".
nonisolated enum LockedFeature {
    enum Tier { case basic, premium }

    static func note(_ tier: Tier) -> String {
        t("subscription.availableOn", ["tier": t(tier == .basic ? "settings.billing.plan.basic" : "settings.billing.plan.premium")])
    }
}

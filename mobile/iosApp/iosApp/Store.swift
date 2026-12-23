import Foundation
import Shared
import StoreKit

/// Plus in Apple's store, for the shared code (IosShop.kt). The server checks the signature of every transaction it gets.
final class Store: StoreKitShop {
    private var updates: Task<Void, Never>?

    init() {
        // Renewals and purchases approved later: the app finds them with `owned` when it opens; here they are only taken note of.
        updates = Task.detached {
            for await result in Transaction.updates {
                if case .verified(let transaction) = result { await transaction.finish() }
            }
        }
    }

    func offer(product: String, done: @escaping (String?, String?, String?) -> Void) {
        Task { @MainActor in
            guard let item = try? await Product.products(for: [product]).first else { return done(nil, nil, nil) }
            var trial: String?
            if let plan = item.subscription, let intro = plan.introductoryOffer, intro.paymentMode == .freeTrial, await plan.isEligibleForIntroOffer {
                trial = Store.length(intro.period, times: intro.periodCount)
            }
            done(item.displayPrice, "\(item.price)", trial)
        }
    }

    /// "P1M", as Google writes it too.
    private static func length(_ period: Product.SubscriptionPeriod, times: Int) -> String? {
        let n = period.value * times
        switch period.unit {
        case .day: return "P\(n)D"
        case .week: return "P\(n * 7)D"
        case .month: return "P\(n)M"
        case .year: return "P\(n)Y"
        @unknown default: return nil
        }
    }

    func buy(product: String, account: String, done: @escaping (String?, String?) -> Void) {
        Task { @MainActor in
            guard let id = UUID(uuidString: account), let item = try? await Product.products(for: [product]).first else { return done(nil, "failed") }
            do {
                switch try await item.purchase(options: [.appAccountToken(id)]) {
                case .success(let result):
                    guard case .verified(let transaction) = result else { return done(nil, "failed") }
                    await transaction.finish()
                    done(result.jwsRepresentation, nil)
                case .userCancelled: done(nil, "cancelled")
                case .pending: done(nil, "waiting")
                @unknown default: done(nil, "failed")
                }
            } catch {
                done(nil, "failed")
            }
        }
    }

    func owned(product: String, done: @escaping (String?) -> Void) {
        Task { @MainActor in
            for await result in Transaction.currentEntitlements {
                if case .verified(let transaction) = result, transaction.productID == product { return done(result.jwsRepresentation) }
            }
            done(nil)
        }
    }
}

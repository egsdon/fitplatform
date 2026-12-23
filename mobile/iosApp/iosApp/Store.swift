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

    func price(product: String, done: @escaping (String?) -> Void) {
        Task { @MainActor in
            done(try? await Product.products(for: [product]).first?.displayPrice)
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

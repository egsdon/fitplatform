package io.fitplatform.data

import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.auth.TokenStore

/** The phone's safe place for tokens, for tests. */
internal class MemoryTokenStore(var tokens: StoredTokens? = null) : TokenStore {
    override fun load() = tokens
    override fun save(tokens: StoredTokens) {
        this.tokens = tokens
    }
    override fun clear() {
        tokens = null
    }
}

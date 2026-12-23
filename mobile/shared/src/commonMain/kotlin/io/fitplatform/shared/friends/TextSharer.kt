package io.fitplatform.shared.friends

import androidx.compose.runtime.Composable

/** Opens the phone's share sheet with a text. */
@Composable
expect fun rememberTextSharer(): (text: String) -> Unit

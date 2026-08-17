package com.deepbassquest.deepbassquestgame.atlas

/*
 * The face the app is wearing on this install.
 *
 *   • [UNSET]  — no decision has landed yet: either a maiden launch, or a
 *                launch that ended without a verdict.
 *   • [STREAM] — the WebView shell.
 *   • [NATIVE] — the native game. Once here the install stays here; neither
 *                a push nor a subsequent config answer can flip it back.
 *
 * The enum values are persisted verbatim (via [Enum.name]) in prefs; renaming
 * them would orphan every already-shipped install's state on the next update.
 */
enum class RouteMode { UNSET, STREAM, NATIVE }

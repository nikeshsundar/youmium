package app.tubehaus.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable

/** this app's own name (it is built from TubeHaus: Settings → About says so) */
const val APP_NAME = "Youmium"
/** its own version (gradle.properties, app.versionName); VERSION is the TubeHaus it is made from */
const val APP_VERSION = "0.5.1"

/** the YouTube design on a phone: the one laid out as YouTube's own app is, edge to edge */
val ytPhone: Boolean
    @Composable @ReadOnlyComposable get() = LocalLook.current == 4 && LocalCompact.current && LocalPlatform.current.touch && !LocalPlatform.current.tv

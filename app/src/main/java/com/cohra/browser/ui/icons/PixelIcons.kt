package com.cohra.browser.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Pixelarticons-style 24×24 crisp rectilinear pixel-grid icon set matching cohra-ui.
 * Built with pure 2×2 pixel unit blocks - zero rounded blobs, crisp at every density.
 */
object PixelIcons {

    private fun px(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private fun ImageVector.Builder.rect(x: Float, y: Float, w: Float, h: Float) {
        path(fill = SolidColor(Color.Black)) {
            moveTo(x, y)
            lineTo(x + w, y)
            lineTo(x + w, y + h)
            lineTo(x, y + h)
            close()
        }
    }

    val ArrowLeft: ImageVector by lazy {
        px("px_arrow_left") {
            rect(5f, 11f, 15f, 2f)
            rect(7f, 9f, 2f, 2f)
            rect(9f, 7f, 2f, 2f)
            rect(11f, 5f, 2f, 2f)
            rect(7f, 13f, 2f, 2f)
            rect(9f, 15f, 2f, 2f)
            rect(11f, 17f, 2f, 2f)
        }
    }

    val ArrowRight: ImageVector by lazy {
        px("px_arrow_right") {
            rect(4f, 11f, 15f, 2f)
            rect(15f, 9f, 2f, 2f)
            rect(13f, 7f, 2f, 2f)
            rect(11f, 5f, 2f, 2f)
            rect(15f, 13f, 2f, 2f)
            rect(13f, 15f, 2f, 2f)
            rect(11f, 17f, 2f, 2f)
        }
    }

    val Reload: ImageVector by lazy {
        px("px_reload") {
            rect(6f, 4f, 10f, 2f)
            rect(4f, 6f, 2f, 12f)
            rect(6f, 18f, 10f, 2f)
            rect(16f, 14f, 2f, 4f)
            rect(16f, 6f, 2f, 4f)
            rect(14f, 8f, 2f, 2f)
            rect(18f, 8f, 2f, 2f)
        }
    }

    val Search: ImageVector by lazy {
        px("px_search") {
            rect(6f, 3f, 8.5f, 2.6f)
            rect(3f, 5.6f, 2.6f, 8.5f)
            rect(14.5f, 5.6f, 2.6f, 8.5f)
            rect(6f, 14.1f, 8.5f, 2.6f)
            rect(14.1f, 14.1f, 2.8f, 2.8f)
            rect(16.2f, 16.2f, 2.8f, 2.8f)
            rect(18.2f, 18.2f, 2.8f, 2.8f)
        }
    }

    val Close: ImageVector by lazy {
        px("px_close") {
            rect(5f, 5f, 2f, 2f)
            rect(7f, 7f, 2f, 2f)
            rect(9f, 9f, 2f, 2f)
            rect(11f, 11f, 2f, 2f)
            rect(13f, 13f, 2f, 2f)
            rect(15f, 15f, 2f, 2f)
            rect(17f, 17f, 2f, 2f)
            rect(17f, 5f, 2f, 2f)
            rect(15f, 7f, 2f, 2f)
            rect(13f, 9f, 2f, 2f)
            rect(9f, 13f, 2f, 2f)
            rect(7f, 15f, 2f, 2f)
            rect(5f, 17f, 2f, 2f)
        }
    }

    val Plus: ImageVector by lazy {
        px("px_plus") {
            rect(11f, 4f, 2f, 16f)
            rect(4f, 11f, 16f, 2f)
        }
    }

    val MoreVertical: ImageVector by lazy {
        px("px_more_vertical") {
            rect(10.3f, 3.3f, 3.4f, 3.4f)
            rect(10.3f, 10.3f, 3.4f, 3.4f)
            rect(10.3f, 17.3f, 3.4f, 3.4f)
        }
    }

    val Bookmark: ImageVector by lazy {
        px("px_bookmark") {
            rect(5f, 3f, 14f, 2f)
            rect(5f, 5f, 2f, 16f)
            rect(17f, 5f, 2f, 16f)
            rect(7f, 17f, 2f, 2f)
            rect(9f, 15f, 2f, 2f)
            rect(11f, 13f, 2f, 2f)
            rect(13f, 15f, 2f, 2f)
            rect(15f, 17f, 2f, 2f)
        }
    }

    val BookmarkFilled: ImageVector by lazy {
        px("px_bookmark_filled") {
            rect(5f, 3f, 14f, 12f)
            rect(5f, 15f, 4f, 4f)
            rect(15f, 15f, 4f, 4f)
            rect(5f, 19f, 2f, 2f)
            rect(17f, 19f, 2f, 2f)
            rect(9f, 15f, 2f, 2f)
            rect(13f, 15f, 2f, 2f)
        }
    }

    val History: ImageVector by lazy {
        px("px_history") {
            rect(7f, 3f, 10f, 2f)
            rect(5f, 5f, 2f, 2f)
            rect(17f, 5f, 2f, 2f)
            rect(3f, 7f, 2f, 10f)
            rect(19f, 7f, 2f, 10f)
            rect(5f, 17f, 2f, 2f)
            rect(17f, 17f, 2f, 2f)
            rect(7f, 19f, 10f, 2f)
            rect(11f, 7f, 2f, 6f)
            rect(13f, 11f, 4f, 2f)
        }
    }

    val Download: ImageVector by lazy {
        px("px_download") {
            rect(11f, 3f, 2f, 11f)
            rect(7f, 10f, 2f, 2f)
            rect(9f, 12f, 2f, 2f)
            rect(13f, 12f, 2f, 2f)
            rect(15f, 10f, 2f, 2f)
            rect(4f, 16f, 2f, 4f)
            rect(18f, 16f, 2f, 4f)
            rect(4f, 19f, 16f, 2f)
        }
    }

    val Share: ImageVector by lazy {
        px("px_share") {
            rect(11f, 3f, 2f, 11f)
            rect(7f, 7f, 2f, 2f)
            rect(9f, 5f, 2f, 2f)
            rect(13f, 5f, 2f, 2f)
            rect(15f, 7f, 2f, 2f)
            rect(4f, 13f, 2f, 7f)
            rect(18f, 13f, 2f, 7f)
            rect(4f, 19f, 16f, 2f)
        }
    }

    val Settings: ImageVector by lazy {
        px("px_settings") {
            rect(4f, 6f, 16f, 2f)
            rect(4f, 16f, 16f, 2f)
            rect(7f, 4f, 4f, 6f)
            rect(13f, 14f, 4f, 6f)
            rect(4f, 11f, 16f, 2f)
            rect(15f, 9f, 4f, 6f)
        }
    }

    val Sun: ImageVector by lazy {
        px("px_sun") {
            rect(9f, 9f, 6f, 6f)
            rect(11f, 3f, 2f, 3f)
            rect(11f, 18f, 2f, 3f)
            rect(3f, 11f, 3f, 2f)
            rect(18f, 11f, 3f, 2f)
            rect(5f, 5f, 2f, 2f)
            rect(17f, 5f, 2f, 2f)
            rect(5f, 17f, 2f, 2f)
            rect(17f, 17f, 2f, 2f)
        }
    }

    val Moon: ImageVector by lazy {
        px("px_moon") {
            rect(9f, 3f, 6f, 2f)
            rect(7f, 5f, 2f, 2f)
            rect(5f, 7f, 2f, 10f)
            rect(7f, 17f, 2f, 2f)
            rect(9f, 19f, 8f, 2f)
            rect(17f, 17f, 2f, 2f)
            rect(13f, 5f, 2f, 8f)
            rect(15f, 13f, 4f, 2f)
            rect(19f, 15f, 2f, 2f)
        }
    }

    val Globe: ImageVector by lazy {
        px("px_globe") {
            rect(7f, 3f, 10f, 2f)
            rect(5f, 5f, 2f, 2f)
            rect(17f, 5f, 2f, 2f)
            rect(3f, 7f, 2f, 10f)
            rect(19f, 7f, 2f, 10f)
            rect(5f, 17f, 2f, 2f)
            rect(17f, 17f, 2f, 2f)
            rect(7f, 19f, 10f, 2f)
            rect(5f, 11f, 14f, 2f)
            rect(11f, 5f, 2f, 14f)
            rect(8f, 7f, 2f, 10f)
            rect(14f, 7f, 2f, 10f)
        }
    }

    val Tabs: ImageVector by lazy {
        px("px_tabs") {
            rect(4f, 4f, 12f, 2f)
            rect(4f, 6f, 2f, 12f)
            rect(4f, 16f, 12f, 2f)
            rect(14f, 6f, 2f, 10f)
            rect(8f, 19f, 12f, 2f)
            rect(18f, 8f, 2f, 11f)
            rect(16f, 8f, 2f, 2f)
        }
    }

    val Lock: ImageVector by lazy {
        px("px_lock") {
            rect(8f, 4f, 8f, 2f)
            rect(6f, 6f, 2f, 4f)
            rect(16f, 6f, 2f, 4f)
            rect(4f, 10f, 16f, 2f)
            rect(4f, 12f, 2f, 8f)
            rect(18f, 12f, 2f, 8f)
            rect(4f, 19f, 16f, 2f)
            rect(11f, 14f, 2f, 3f)
        }
    }

    val Shield: ImageVector by lazy {
        px("px_shield") {
            rect(4f, 3f, 16f, 2f)
            rect(4f, 5f, 2f, 9f)
            rect(18f, 5f, 2f, 9f)
            rect(6f, 14f, 2f, 3f)
            rect(16f, 14f, 2f, 3f)
            rect(8f, 17f, 2f, 2f)
            rect(14f, 17f, 2f, 2f)
            rect(10f, 19f, 4f, 2f)
        }
    }

    val ExternalLink: ImageVector by lazy {
        px("px_external_link") {
            rect(13f, 4f, 7f, 2f)
            rect(18f, 6f, 2f, 5f)
            rect(15f, 7f, 2f, 2f)
            rect(13f, 9f, 2f, 2f)
            rect(11f, 11f, 2f, 2f)
            rect(4f, 6f, 6f, 2f)
            rect(4f, 8f, 2f, 12f)
            rect(4f, 18f, 14f, 2f)
            rect(16f, 14f, 2f, 4f)
        }
    }

    val Edit: ImageVector by lazy {
        px("px_edit") {
            rect(15f, 4f, 3f, 2f)
            rect(17f, 6f, 2f, 3f)
            rect(13f, 6f, 2f, 2f)
            rect(11f, 8f, 2f, 2f)
            rect(9f, 10f, 2f, 2f)
            rect(7f, 12f, 2f, 2f)
            rect(5f, 14f, 2f, 5f)
            rect(5f, 17f, 5f, 2f)
            rect(10f, 15f, 2f, 2f)
            rect(12f, 13f, 2f, 2f)
            rect(14f, 11f, 2f, 2f)
        }
    }

    val Trash: ImageVector by lazy {
        px("px_trash") {
            rect(9f, 3f, 6f, 2f)
            rect(4f, 5f, 16f, 2f)
            rect(6f, 7f, 2f, 12f)
            rect(16f, 7f, 2f, 12f)
            rect(6f, 19f, 12f, 2f)
            rect(10f, 9f, 2f, 8f)
            rect(13f, 9f, 2f, 8f)
        }
    }

    val Check: ImageVector by lazy {
        px("px_check") {
            rect(4f, 11f, 2f, 2f)
            rect(6f, 13f, 2f, 2f)
            rect(8f, 15f, 2f, 2f)
            rect(10f, 13f, 2f, 2f)
            rect(12f, 11f, 2f, 2f)
            rect(14f, 9f, 2f, 2f)
            rect(16f, 7f, 2f, 2f)
            rect(18f, 5f, 2f, 2f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        px("px_chevron_right") {
            rect(9f, 5f, 2f, 2f)
            rect(11f, 7f, 2f, 2f)
            rect(13f, 9f, 2f, 2f)
            rect(15f, 11f, 2f, 2f)
            rect(13f, 13f, 2f, 2f)
            rect(11f, 15f, 2f, 2f)
            rect(9f, 17f, 2f, 2f)
        }
    }

    val Home: ImageVector by lazy {
        px("px_home") {
            rect(10.5f, 2.5f, 3f, 2.6f)
            rect(8f, 4.8f, 2.6f, 2.6f)
            rect(13.4f, 4.8f, 2.6f, 2.6f)
            rect(5.8f, 7.1f, 2.6f, 2.6f)
            rect(15.6f, 7.1f, 2.6f, 2.6f)
            rect(3.8f, 9.4f, 2.6f, 2.6f)
            rect(17.6f, 9.4f, 2.6f, 2.6f)
            rect(3.8f, 11.4f, 2.6f, 9.6f)
            rect(17.6f, 11.4f, 2.6f, 9.6f)
            rect(3.8f, 18.8f, 16.4f, 2.6f)
            rect(9.6f, 13.5f, 4.8f, 5.6f)
        }
    }

    val Copy: ImageVector by lazy {
        px("px_copy") {
            rect(4f, 4f, 11f, 2f)
            rect(4f, 6f, 2f, 11f)
            rect(8f, 8f, 12f, 2f)
            rect(8f, 10f, 2f, 10f)
            rect(18f, 10f, 2f, 10f)
            rect(8f, 19f, 12f, 2f)
        }
    }

    val Monitor: ImageVector by lazy {
        px("px_monitor") {
            rect(3f, 4f, 18f, 2f)
            rect(3f, 6f, 2f, 10f)
            rect(19f, 6f, 2f, 10f)
            rect(3f, 15f, 18f, 2f)
            rect(10f, 17f, 4f, 2f)
            rect(7f, 19f, 10f, 2f)
        }
    }

    val Menu: ImageVector by lazy {
        px("px_menu") {
            rect(4f, 6f, 16f, 2f)
            rect(4f, 11f, 16f, 2f)
            rect(4f, 16f, 16f, 2f)
        }
    }

    val Pin: ImageVector by lazy {
        px("px_pin") {
            rect(8f, 3f, 8f, 2f)
            rect(9f, 5f, 2f, 6f)
            rect(13f, 5f, 2f, 6f)
            rect(6f, 11f, 12f, 2f)
            rect(11f, 13f, 2f, 8f)
        }
    }

    val ChevronLeft: ImageVector by lazy {
        px("px_chevron_left") {
            rect(14f, 5f, 2f, 2f)
            rect(12f, 7f, 2f, 2f)
            rect(10f, 9f, 2f, 2f)
            rect(8f, 11f, 2f, 2f)
            rect(10f, 13f, 2f, 2f)
            rect(12f, 15f, 2f, 2f)
            rect(14f, 17f, 2f, 2f)
        }
    }

    val Zap: ImageVector by lazy {
        px("px_zap") {
            rect(12f, 3f, 2f, 4f)
            rect(10f, 5f, 2f, 4f)
            rect(8f, 7f, 2f, 4f)
            rect(6f, 9f, 10f, 2f)
            rect(10f, 11f, 8f, 2f)
            rect(14f, 13f, 2f, 4f)
            rect(12f, 15f, 2f, 4f)
            rect(10f, 17f, 2f, 4f)
        }
    }

    val Folder: ImageVector by lazy {
        px("px_folder") {
            rect(3f, 5f, 7f, 2f)
            rect(10f, 7f, 11f, 2f)
            rect(3f, 7f, 2f, 12f)
            rect(19f, 9f, 2f, 10f)
            rect(3f, 17f, 18f, 2f)
        }
    }

    val FolderPlus: ImageVector by lazy {
        px("px_folder_plus") {
            rect(3f, 5f, 7f, 2f)
            rect(10f, 7f, 11f, 2f)
            rect(3f, 7f, 2f, 12f)
            rect(19f, 9f, 2f, 10f)
            rect(3f, 17f, 18f, 2f)
            rect(11f, 10f, 2f, 6f)
            rect(9f, 12f, 6f, 2f)
        }
    }

    val ChevronUp: ImageVector by lazy {
        px("px_chevron_up") {
            rect(11f, 8f, 2f, 2f)
            rect(9f, 10f, 2f, 2f)
            rect(13f, 10f, 2f, 2f)
            rect(7f, 12f, 2f, 2f)
            rect(15f, 12f, 2f, 2f)
            rect(5f, 14f, 2f, 2f)
            rect(17f, 14f, 2f, 2f)
        }
    }

    val ChevronDown: ImageVector by lazy {
        px("px_chevron_down") {
            rect(5f, 8f, 2f, 2f)
            rect(17f, 8f, 2f, 2f)
            rect(7f, 10f, 2f, 2f)
            rect(15f, 10f, 2f, 2f)
            rect(9f, 12f, 2f, 2f)
            rect(13f, 12f, 2f, 2f)
            rect(11f, 14f, 2f, 2f)
        }
    }

    val Grid: ImageVector by lazy {
        px("px_grid") {
            rect(4f, 4f, 7f, 7f)
            rect(13f, 4f, 7f, 7f)
            rect(4f, 13f, 7f, 7f)
            rect(13f, 13f, 7f, 7f)
        }
    }

    val Resize: ImageVector by lazy {
        px("px_resize") {
            // Left arrow head
            rect(3f, 11f, 2f, 2f)
            rect(5f, 9f, 2f, 2f)
            rect(5f, 13f, 2f, 2f)
            // Right arrow head
            rect(19f, 11f, 2f, 2f)
            rect(17f, 9f, 2f, 2f)
            rect(17f, 13f, 2f, 2f)
            // Horizontal bar
            rect(5f, 11f, 14f, 2f)
        }
    }

    val Volume: ImageVector by lazy {
        px("px_volume") {
            // Speaker body
            rect(4f, 9f, 3f, 6f)
            rect(7f, 7f, 2f, 10f)
            rect(9f, 5f, 2f, 14f)
            // Sound waves
            rect(14f, 9f, 2f, 6f)
            rect(18f, 6f, 2f, 12f)
        }
    }

    val Camera: ImageVector by lazy {
        px("px_camera") {
            // Top viewfinder hump
            rect(8f, 5f, 8f, 2f)
            // Outer body
            rect(3f, 7f, 18f, 2f)
            rect(3f, 17f, 18f, 2f)
            rect(3f, 7f, 2f, 12f)
            rect(19f, 7f, 2f, 12f)
            // Lens ring
            rect(10f, 11f, 4f, 4f)
        }
    }

    val Mic: ImageVector by lazy {
        px("px_mic") {
            // Capsule
            rect(9f, 4f, 6f, 9f)
            // Cradle
            rect(6f, 10f, 2f, 4f)
            rect(16f, 10f, 2f, 4f)
            rect(8f, 14f, 8f, 2f)
            // Stem & base
            rect(11f, 16f, 2f, 3f)
            rect(8f, 19f, 8f, 2f)
        }
    }

    val MapPin: ImageVector by lazy {
        px("px_map_pin") {
            // Pin head
            rect(8f, 3f, 8f, 2f)
            rect(6f, 5f, 2f, 6f)
            rect(16f, 5f, 2f, 6f)
            // Center dot
            rect(10f, 7f, 4f, 4f)
            // Tapered tail
            rect(7f, 11f, 2f, 3f)
            rect(15f, 11f, 2f, 3f)
            rect(9f, 14f, 2f, 3f)
            rect(13f, 14f, 2f, 3f)
            rect(11f, 17f, 2f, 4f)
        }
    }

    val Bell: ImageVector by lazy {
        px("px_bell") {
            // Top loop
            rect(11f, 3f, 2f, 2f)
            // Dome & body
            rect(8f, 5f, 8f, 2f)
            rect(6f, 7f, 2f, 7f)
            rect(16f, 7f, 2f, 7f)
            // Rim
            rect(4f, 14f, 16f, 2f)
            // Clapper
            rect(10f, 18f, 4f, 2f)
        }
    }
}

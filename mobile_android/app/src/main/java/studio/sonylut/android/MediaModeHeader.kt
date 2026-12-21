package studio.sonylut.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class MediaMode(val title: String) { PHOTO("照片"), VIDEO("视频") }

@Composable
internal fun MediaModeHeader(
    current: MediaMode,
    busy: Boolean,
    fileName: String?,
    detail: String?,
    onSwitch: () -> Unit,
    onReplace: () -> Unit,
    onHome: (() -> Unit)? = null,
    onOpenPhotos: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .then(
                    if (onHome != null) Modifier
                        .clickable(enabled = !busy, onClickLabel = "返回首页", onClick = onHome)
                        .semantics { contentDescription = "首页" }
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            StudioSignature(Modifier.size(25.dp, 21.dp))
        }
        Row(
            Modifier.selectableGroup().clip(CircleShape).background(StudioPalette.RecessedTrack)
                .border(0.75.dp, StudioPalette.Hairline, CircleShape).padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (mode in MediaMode.values()) {
                val active = mode == current
                Box(
                    Modifier.testTag("media_${mode.name}").clip(CircleShape)
                        .background(if (active) StudioPalette.ActivePillWhite else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(
                            selected = active, enabled = !busy || active, role = Role.Tab,
                            onClick = { if (!active) onSwitch() }
                        )
                        .widthIn(min = 52.dp).heightIn(min = 32.dp).padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        mode.title, maxLines = 1, fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            active -> StudioPalette.Copper
                            busy -> StudioPalette.InkDisabled
                            else -> StudioPalette.InkSecondary
                        }
                    )
                }
            }
        }
        if (fileName == null) {
            Spacer(Modifier.weight(1f))
            Text(
                "光匣 · LumenLUT", maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = StudioPalette.InkPrimary
            )
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .then(
                        if (onOpenPhotos != null && current == MediaMode.PHOTO) {
                            Modifier.clickable(enabled = !busy, onClick = onOpenPhotos)
                        } else Modifier
                    )
                    .padding(horizontal = 2.dp, vertical = 1.dp)
            ) {
                Text(
                    fileName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = StudioPalette.InkPrimary
                )
                if (detail != null) {
                    Text(
                        if (onOpenPhotos != null && current == MediaMode.PHOTO) "$detail  ▾" else detail,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontSize = 10.sp, lineHeight = 13.sp, color = StudioPalette.InkSecondary
                    )
                }
            }
            PorcelainPillButton(
                onClick = onReplace, enabled = !busy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    "换${current.title}", maxLines = 1, fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (busy) StudioPalette.InkDisabled else StudioPalette.InkPrimary
                )
            }
        }
    }
}

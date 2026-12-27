package app.arsumind.android.core.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.arsumind.android.domain.CostStatus

/**
 * Status badge ALWAYS renders icon + label per build plan section 03.
 */
@Composable
fun CostStatusBadge(
    status: CostStatus,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val (label, icon, tint) = when (status) {
        CostStatus.VERIFIED_FREE -> Triple(s.statusVerifiedFree, Icons.Rounded.CheckCircle, colors.freeSuccess)
        CostStatus.LIMITED_FREE -> Triple(s.statusLimitedFree, Icons.Rounded.Bolt, colors.limitedWarning)
        CostStatus.PAID -> Triple(s.statusPaid, Icons.Rounded.Sell, colors.errorBlocked)
        CostStatus.UNKNOWN -> Triple(s.statusUnknown, Icons.AutoMirrored.Rounded.HelpOutline, colors.limitedWarning)
        CostStatus.LOCAL -> Triple(s.statusLocal, Icons.Rounded.PhoneAndroid, colors.cyanFocus)
    }

    val shape = RoundedCornerShape(999.dp)
    val baseModifier = modifier
        .clip(shape)
        .background(tint.copy(alpha = if (colors.isDark) 0.14f else 0.10f))
        .then(
            if (onClick != null) {
                Modifier
                    .defaultMinSize(minHeight = if (compact) 32.dp else ArsuSpacing.minTouch)
                    .clickable(role = Role.Button, onClick = onClick)
            } else {
                Modifier
            }
        )
        .semantics { contentDescription = label }

    Row(
        modifier = baseModifier.padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(if (compact) 14.dp else 16.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = ArsuType.metadata,
            color = tint
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val colors = ArsuTheme.colors
    Surface(
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = if (colors.isDark) 0.14f else 0.10f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(text = label, style = ArsuType.metadata, color = tint)
        }
    }
}

@Composable
fun ArsuPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val colors = ArsuTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = ArsuSpacing.primaryButtonHeight),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            disabledContainerColor = colors.raisedSheet,
            disabledContentColor = colors.secondaryText.copy(alpha = 0.55f)
        )
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, style = ArsuType.button)
    }
}

@Composable
fun ArsuSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val colors = ArsuTheme.colors
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = ArsuSpacing.primaryButtonHeight),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.divider),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primaryText)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, style = ArsuType.button)
    }
}

@Composable
fun ProviderAvatar(
    initials: String,
    modifier: Modifier = Modifier,
    accent: Color = ArsuTheme.colors.primary
) {
    val colors = ArsuTheme.colors
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = if (colors.isDark) 0.18f else 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials.take(2).uppercase(),
            style = ArsuType.button,
            color = accent
        )
    }
}

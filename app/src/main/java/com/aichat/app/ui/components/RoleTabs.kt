package com.aichat.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.blueGlass
import com.aichat.app.ui.theme.liquidGlass

/** 将数量单独排一行，避免大字号或多位数把最后一项挤出屏幕。 */
@Composable
internal fun RoleTabs(
    sections: List<Pair<String, Int>>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val glass = LocalGlassStyle.current
    val cell = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp)
            .liquidGlass(22.dp, elevation = 4.dp).padding(4.dp).selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sections.forEachIndexed { index, (title, count) ->
            val active = index == selected
            Column(
                modifier = Modifier.weight(1f)
                    .then(if (active) Modifier.blueGlass(cell) else Modifier.clip(cell))
                    .selectable(selected = active, role = Role.Tab) { onSelect(index) }
                    .padding(horizontal = 4.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold, color = if (active) Color.White else glass.textPrimary,
                )
                Text(
                    count.toString(), style = MaterialTheme.typography.labelMedium,
                    color = if (active) Color.White else glass.textSecondary,
                )
            }
        }
    }
}

package se.gendut.klipp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import se.gendut.klipp.engine.Matte
import se.gendut.klipp.engine.Matte17u

/**
 * Klipp Lab: Project settings › Matte - black bars of a cinema shape over the whole picture (the frame keeps its size),
 * and a reveal at the playhead: the bars open to the whole frame, or close in. [draft] is applied with the dialog's Save.
 */
@Composable
fun MatteSection17u(draft: Matte?, playhead: Float, onChange: (Matte?) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Text("Matte (bars)", color = K.OnSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.help17u("Matte (bars)", Help17uText.MATTE))
        FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SpringChip("Off", draft == null, { onChange(null) }, Modifier.testTag("matte:off"))
            for (a in Matte17u.ASPECTS) {
                SpringChip(Matte17u.label(a), draft != null && kotlin.math.abs(draft.aspect - a) < 0.005f,
                    { onChange((draft ?: Matte(a)).copy(aspect = a)) }, Modifier.testTag("matte:${Matte17u.label(a)}"))
            }
        }
        if (draft != null) {
            Text("Reveal", color = K.OnSurfaceVar, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SpringChip("None", draft.reveal == Matte.NONE, { onChange(draft.copy(reveal = Matte.NONE)) }, Modifier.testTag("matte:none"))
                SpringChip("Open at the playhead", draft.reveal == Matte.OPEN, { onChange(draft.copy(reveal = Matte.OPEN, at = playhead.toDouble())) }, Modifier.testTag("matte:open"))
                SpringChip("Close at the playhead", draft.reveal == Matte.CLOSE, { onChange(draft.copy(reveal = Matte.CLOSE, at = playhead.toDouble())) }, Modifier.testTag("matte:close"))
            }
            if (draft.reveal != Matte.NONE) {
                FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (d in listOf(1.0, 2.0, 3.0, 5.0)) {
                        SpringChip("%.0f s".format(d), kotlin.math.abs(draft.dur - d) < 0.01, { onChange(draft.copy(dur = d)) }, Modifier.testTag("matte:dur$d"))
                    }
                }
                Text("From ${formatTc(draft.at.toFloat())}, over ${"%.0f".format(draft.dur)} s", color = K.OnSurfaceVar, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

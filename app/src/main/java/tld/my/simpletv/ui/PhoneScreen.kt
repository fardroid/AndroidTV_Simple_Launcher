package tld.my.simpletv.ui

// Settings → Home screen → Set up from a phone: the code to scan and the address of the page the phone opens (Phone.kt). The page
// works while this screen is open; Back closes both.

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tld.my.simpletv.PhonePage
import tld.my.simpletv.R
import tld.my.simpletv.str

@Composable
fun PhoneScreen(phone: PhonePage, close: () -> Unit) {
    var connected by remember { mutableStateOf(false) }
    LaunchedEffect(phone.open) {
        if (!phone.open) { close(); return@LaunchedEffect }       // the launcher went to the back, and the page with it
        var n = 0
        while (true) {
            val now = System.currentTimeMillis()
            connected = phone.connected(now)
            if (phone.idle(now)) { close(); return@LaunchedEffect }
            // no network yet, or another address now
            if (n++ % 5 == 0) phone.connect()
            delay(1000)
        }
    }
    val address = phone.address
    Box(Modifier.fillMaxSize().background(Color(Themes.current.screen)), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.width(1600.dp).padding(top = 84.dp)) {
            BasicText(str(R.string.set_up_from_phone), style = text(46f, 600))
            BasicText(str(R.string.phone_sub), Modifier.padding(top = 10.dp, bottom = 40.dp), style = text(21f, 400, Hue.textMuted))
            Box(Modifier.width(1600.dp).height(540.dp).background(Color(0x13FFFFFF), RoundedCornerShape(28.dp)).padding(40.dp)) {
                if (address == null) BasicText(str(if (phone.noServer) R.string.phone_no_server else R.string.phone_no_network), style = text(29f, 400, lineHeight = 1.45f))
                else Row {
                    val code = remember(address) { qrMatrix("$address/") }
                    Canvas(Modifier.size(460.dp)) {
                        // each of its squares a whole number of pixels, on white with a margin of four squares
                        drawRoundRect(Color.White, cornerRadius = CornerRadius(24f * density))
                        val n = code?.size ?: return@Canvas
                        val k = (size.width / (n + 8)).toInt().toFloat(); val from = ((size.width - n * k) / 2).toInt().toFloat()
                        for (y in 0 until n) for (x in 0 until n) if (code[y][x]) drawRect(Color.Black, Offset(from + x * k, from + y * k), Size(k, k))
                    }
                    Spacer(Modifier.width(64.dp))
                    Column(Modifier.weight(1f).height(460.dp)) {
                        BasicText(str(R.string.phone_scan), Modifier.padding(top = 14.dp), style = text(29f, 400, lineHeight = 1.45f))
                        BasicText(str(R.string.phone_or_open), Modifier.padding(top = 22.dp), style = text(22f, 400, Hue.textSecondary, 1.45f))
                        BasicText(address, Modifier.padding(top = 6.dp, bottom = 26.dp), style = text(40f, 600, lineHeight = 1.35f), maxLines = 1)
                        BasicText(str(R.string.phone_same_network), style = text(22f, 400, Hue.textSecondary, 1.45f))
                        BasicText(str(R.string.phone_while_open), style = text(22f, 400, Hue.textSecondary, 1.45f))
                        Spacer(Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (connected) LineGlyph(Glyph.CHECK, Modifier.padding(end = 14.dp).size(36.dp), Color(0xFF30D158), 2.4f)
                            BasicText(str(if (connected) R.string.phone_connected else R.string.phone_waiting), style = text(29f, 400, if (connected) Hue.textPrimary else Hue.textMuted))
                        }
                    }
                }
            }
        }
    }
}

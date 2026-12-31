package app.swaga.browser.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.R
import app.swaga.browser.themes.LocalSwaga

@Composable
fun CatEntryOverlay(onDismiss: () -> Unit) {
    val c = LocalSwaga.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .90f)).clickable { onDismiss() }, contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth(.88f).clip(RoundedCornerShape(26.dp)).background(c.surface).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.swaga_cat_selfie), contentDescription = "Кот с селфи-палкой", modifier = Modifier.fillMaxWidth().aspectRatio(1f), contentScale = ContentScale.Fit)
            Spacer(Modifier.height(10.dp))
            Text("Свага-кот проверяет вход", color = c.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("Нажми, чтобы продолжить", color = c.dim, fontSize = 11.sp)
        }
    }
}
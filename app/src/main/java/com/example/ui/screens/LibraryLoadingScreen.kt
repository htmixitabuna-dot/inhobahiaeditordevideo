package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.SoftLilac
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun LibraryLoadingScreen(
  userName: String,
  userEmail: String,
) {
  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(Color(0xFF140B29), ObsidianBg)
          )
        )
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(24.dp)
        .testTag("library_loading_screen"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Box(
        modifier =
          Modifier.size(88.dp)
            .clip(RoundedCornerShape(22.dp))
            .border(2.dp, SoftLilac.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
            .background(ObsidianCard)
      ) {
        AsyncImage(
          model = "file:///android_asset/editor_logo.jpg",
          contentDescription = "Logo Editor Pro Inho Bahia",
          contentScale = ContentScale.Crop,
          error = painterResource(id = R.drawable.inho_launcher_icon),
          modifier = Modifier.fillMaxSize(),
        )
      }

      Spacer(modifier = Modifier.height(24.dp))

      CircularProgressIndicator(
        color = NeonPurple,
        trackColor = Color(0xFF2B1D47),
        strokeWidth = 4.dp,
        modifier = Modifier.size(44.dp),
      )

      Spacer(modifier = Modifier.height(20.dp))

      Text(
        text = "Carregando sua Biblioteca...",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = TextPrimary,
        textAlign = TextAlign.Center,
      )

      if (userEmail.isNotBlank() || userName.isNotBlank()) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text =
            if (userEmail.isNotBlank()) "Biblioteca de: $userEmail"
            else userName,
          style = MaterialTheme.typography.bodyMedium,
          color = TextSecondary,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

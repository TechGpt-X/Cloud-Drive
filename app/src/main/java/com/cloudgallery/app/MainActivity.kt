package com.cloudgallery.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import coil.Coil
import com.cloudgallery.app.data.local.prefs.UserPreferences
import com.cloudgallery.app.ui.navigation.CloudGalleryApp
import com.cloudgallery.app.ui.theme.CloudGalleryTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission result handled gracefully by OS notification subsystem */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as CloudGalleryApplication).container
        Coil.setImageLoader(container.imageLoader)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        lifecycleScope.launch {
            val prefs = container.prefsRepository.preferences.first()
            if (prefs.autoRefreshOnWifi) {
                container.transferRepository.schedulePeriodicSync(wifiOnly = true)
            }
        }

        setContent {
            val prefs by container.prefsRepository.preferences.collectAsState(initial = UserPreferences())
            CloudGalleryTheme(themeMode = prefs.themeMode) {
                CloudGalleryApp(container = container)
            }
        }
    }
}

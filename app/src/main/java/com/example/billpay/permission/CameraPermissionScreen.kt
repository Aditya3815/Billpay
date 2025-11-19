package com.example.billpay.permission
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Snackbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

val Context.dataStore by preferencesDataStore(name = "app_prefs")

@Composable
fun CameraPermission(){
    val context = LocalContext.current
    val scope = rememberCoroutineScope()



    val firstTimeKey = booleanPreferencesKey("is_first_time")
    var isFirstTime by remember { mutableStateOf(true) }


    LaunchedEffect(Unit) {
        val prefs = context.dataStore.data.first()
        isFirstTime = prefs[firstTimeKey] ?: true
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if(isGranted){
            scope.launch {
                context.dataStore.edit { it[firstTimeKey] = false }
            }
        }
    }

    // If first time, check and request permission
    LaunchedEffect(isFirstTime) {
        if (isFirstTime) {
            val permissionStatus = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            )
            if (permissionStatus != PackageManager.PERMISSION_GRANTED) {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            } else {
                // Already granted
                scope.launch {
                    context.dataStore.edit { it[firstTimeKey] = false }
                }
            }
        }
    }
}

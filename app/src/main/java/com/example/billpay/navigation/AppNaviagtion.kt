package com.example.billpay.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.billpay.screen.camera.CameraScreen
import com.example.billpay.screen.MainScreen

@Composable
fun AppNavigation(){
    val navController = rememberNavController()
    NavHost(navController, startDestination = "main"){
        composable("main"){ MainScreen(Modifier, navController) }
        composable("camera"){ CameraScreen() }
    }
}
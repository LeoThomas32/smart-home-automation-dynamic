package com.example.homeautomation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.homeautomation.model.User
import com.example.homeautomation.mqtt.MqttHelper
import com.example.homeautomation.ui.theme.Accent
import com.example.homeautomation.ui.theme.Surface
import com.example.homeautomation.ui.theme.TextSoft
import com.google.gson.Gson
import kotlinx.coroutines.launch

/**
 * The primary authentication screen for the application.
 *
 * It provides a unified interface for both user login and account registration.
 * All authentication requests are proxied through the [MqttHelper] to the backend service.
 *
 * Features:
 * - Real-time username validation.
 * - Support for both login and sign-up workflows.
 * - Visual feedback for loading states and error messages.
 *
 * @param mqtt The [MqttHelper] used to communicate with the authentication backend.
 * @param onLoginSuccess Callback triggered when authentication is successful,
 *     providing the [User] context.
 */
@Composable
fun LoginScreen(
    mqtt: MqttHelper,
    onLoginSuccess: (User) -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isSignUp by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    
    val scope = rememberCoroutineScope()
    val gson = Gson()

    // Validation: Ensures username only contains alphanumeric characters.
    val containsSpecialSymbols = remember(username) {
        username.isNotEmpty() && !username.all { it.isLetterOrDigit() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (isSignUp) "Create Account" else "Welcome Back",
            color = Color.White,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = if (isSignUp) "Sign up for a new smart home" else "Login to your smart home",
            color = TextSoft,
            fontSize = 16.sp
        )

        Spacer(modifier = Modifier.height(48.dp))

        // Username Input
        OutlinedTextField(
            value = username,
            onValueChange = { 
                username = it
                error = null 
            },
            label = { Text("Username") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            isError = containsSpecialSymbols,
            supportingText = {
                if (containsSpecialSymbols) {
                    Text("No special symbols allowed (only letters & numbers)", color = Color.Red)
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = if (containsSpecialSymbols) Color.Red else Accent,
                unfocusedBorderColor = if (containsSpecialSymbols) Color.Red else Surface,
                focusedLabelColor = if (containsSpecialSymbols) Color.Red else Accent,
                unfocusedLabelColor = TextSoft
            )
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Password Input
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Accent,
                unfocusedBorderColor = Surface,
                focusedLabelColor = Accent,
                unfocusedLabelColor = TextSoft
            )
        )

        // Confirm Password (Only visible in Sign Up mode)
        if (isSignUp) {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it; error = null },
                label = { Text("Confirm Password") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = Surface,
                    focusedLabelColor = Accent,
                    unfocusedLabelColor = TextSoft
                )
            )
        }

        // Display error message if any
        if (error != null) {
            Text(
                text = error!!,
                color = Color.Red,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Action Button (Login or Sign Up)
        Button(
            onClick = {
                // Pre-submission validation
                if (username.isEmpty() || password.isEmpty()) {
                    error = "Please fill all fields"
                    return@Button
                }
                
                if (containsSpecialSymbols) {
                    error = "Username contains unsupported characters"
                    return@Button
                }

                if (isSignUp && password != confirmPassword) {
                    error = "Passwords do not match"
                    return@Button
                }
                
                isLoading = true
                scope.launch {
                    try {
                        val lowerUsername = username.lowercase().trim()
                        if (isSignUp) {
                            // Register Request
                            val response = mqtt.request("register", mapOf("username" to lowerUsername, "password" to password))
                            if (response != null) {
                                val resMap = gson.fromJson(response, Map::class.java)
                                if (resMap["success"] == true) {
                                    isSignUp = false
                                    error = "Registration successful! Please login."
                                    username = ""
                                    password = ""
                                    confirmPassword = ""
                                } else {
                                    error = resMap["message"] as? String ?: "Registration failed"
                                }
                            } else {
                                error = "Service timeout"
                            }
                        } else {
                            // Login Request
                            val response = mqtt.request("login", mapOf("username" to lowerUsername, "password" to password))
                            if (response != null) {
                                val resMap = gson.fromJson(response, Map::class.java)
                                if (resMap["success"] == true) {
                                    onLoginSuccess(User(id = lowerUsername, name = lowerUsername.replaceFirstChar { it.uppercase() }, houses = emptyList()))
                                } else {
                                    error = "Invalid username or password"
                                }
                            } else {
                                error = "Service timeout"
                            }
                        }
                    } catch (e: Exception) {
                        error = "Connection error: ${e.message}"
                    } finally {
                        isLoading = false
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
            enabled = !isLoading
        ) {
            if (isLoading) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
            } else {
                Text(if (isSignUp) "Sign Up" else "Login", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // Toggle between Login and Sign Up
        Text(
            text = if (isSignUp) "Already have an account? Login" else "Don't have an account? Sign Up",
            color = Accent,
            modifier = Modifier.clickable { isSignUp = !isSignUp; error = null }
        )
    }
}

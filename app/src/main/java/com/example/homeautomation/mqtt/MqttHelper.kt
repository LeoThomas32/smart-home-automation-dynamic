package com.example.homeautomation.mqtt

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Orchestrates MQTT communication for the application.
 *
 * This class manages the connection lifecycle, persistent subscriptions, and implements
 * an asynchronous request-response pattern used for interactions with the backend services.
 * It uses the Paho MQTT client with a WebSocket transport.
 *
 * @property context The Android [Context] used for system-level operations and logging.
 */
class MqttHelper(private val context: Context) {
    // Broker endpoint. HiveMQ public broker is used for demonstration.
    private val broker = "ws://broker.hivemq.com:8000/mqtt"
    private var client: MqttClient? = null
    
    // Internal set to keep track of topics the app should be subscribed to.
    private val subscriptions = mutableSetOf<String>()
    
    // Coroutine scope for background IO operations (publishing, connecting).
    private val ioScope = CoroutineScope(Dispatchers.IO)
    private val gson = Gson()

    /**
     * Unique identity for this application instance, used to route private service responses.
     */
    val appInstanceId = UUID.randomUUID().toString().take(8)
    
    // MQTT topics for the request-response bridge.
    private val responseTopic = "home/service/response/$appInstanceId"
    private val requestTopic = "home/service/request"

    // Thread-safe map for matching asynchronous service responses back to the originating requests.
    private val pendingRequests = ConcurrentHashMap<String, (String) -> Unit>()

    // Consumer-provided callback for general broadcast messages.
    private var onMessageReceived: ((String, String) -> Unit)? = null

    /**
     * Registers a listener to be notified of incoming MQTT messages on subscribed topics.
     *
     * Note: Private service responses are filtered out and handled internally.
     *
     * @param callback A lambda function receiving the topic and the payload as strings.
     */
    fun setCallback(callback: (String, String) -> Unit) {
        onMessageReceived = callback
    }

    /**
     * Establishes a connection to the MQTT broker.
     * Automatically handles reconnections and restores active subscriptions.
     * 
     * @param onConnected Optional block invoked on successful connection.
     */
    fun connect(onConnected: () -> Unit = {}) {
        ioScope.launch {
            try {
                if (client == null) {
                    // Initialize the Paho client using web sockets and memory persistence.
                    client = MqttClient(broker, "App_$appInstanceId", MemoryPersistence())
                    client?.setCallback(object : MqttCallbackExtended {
                        override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                            Log.i("MQTT", "Connected to Broker. Subscribing to private response topic: $responseTopic")
                            
                            // 1. Subscribe to instance-specific responses.
                            subscribeInternal(responseTopic)
                            // 2. Restore all previously registered topics.
                            subscriptions.forEach { subscribeInternal(it) }
                            onConnected()
                        }
                        override fun connectionLost(cause: Throwable?) {
                            Log.w("MQTT", "Connection lost: ${cause?.message}")
                        }
                        override fun messageArrived(topic: String?, message: MqttMessage?) {
                            val safeTopic = topic ?: ""
                            val payload = String(message?.payload ?: byteArrayOf()).trim()
                            
                            if (safeTopic == responseTopic) {
                                // Direct private responses to the request matching logic.
                                handleServiceResponse(payload)
                            } else {
                                // Forward all other broadcasts to the general app listener.
                                onMessageReceived?.invoke(safeTopic, payload)
                            }
                        }
                        override fun deliveryComplete(token: IMqttDeliveryToken?) {}
                    })
                }

                if (client?.isConnected != true) {
                    val options = MqttConnectOptions().apply {
                        isCleanSession = true
                        isAutomaticReconnect = true
                    }
                    client?.connect(options)
                } else {
                    onConnected()
                }
            } catch (e: Exception) {
                Log.e("MQTT", "Connection error: ${e.message}")
            }
        }
    }

    /**
     * Correlates an incoming service response with a pending request ID.
     */
    private fun handleServiceResponse(payload: String) {
        try {
            val type = object : com.google.gson.reflect.TypeToken<Map<String, Any>>() {}.type
            val map: Map<String, Any> = gson.fromJson(payload, type)
            val requestId = map["request_id"] as? String
            
            if (requestId != null && pendingRequests.containsKey(requestId)) {
                pendingRequests[requestId]?.invoke(payload)
                pendingRequests.remove(requestId)
            }
        } catch (e: Exception) {
            Log.e("MQTT", "Failed to parse service response: ${e.message}")
        }
    }

    /**
     * Performs a high-level asynchronous request to the backend service.
     * Suspends until a response is received or the timeout expires.
     * 
     * @param action The operation to perform (e.g., "get_config", "login").
     * @param data Payload parameters for the operation.
     * @return The response JSON string or null if timeout/error occurs.
     */
    suspend fun request(action: String, data: Map<String, Any> = emptyMap()): String? {
        val requestId = UUID.randomUUID().toString().take(6)
        val fullRequest = data.toMutableMap().apply {
            put("action", action)
            put("client_id", appInstanceId)
            put("request_id", requestId)
        }

        // Wait for connectivity if a connection attempt is in progress.
        var retryCount = 0
        while (client?.isConnected != true && retryCount < 50) {
            kotlinx.coroutines.delay(100)
            retryCount++
        }

        if (client?.isConnected != true) {
            Log.e("MQTT", "Service request aborted: Broker not reachable")
            return null
        }

        return withTimeoutOrNull(10000) { // 10 second timeout for service calls.
            suspendCancellableCoroutine { continuation ->
                // Register local callback for this specific request ID.
                pendingRequests[requestId] = { response ->
                    continuation.resume(response)
                }
                
                val jsonPayload = gson.toJson(fullRequest)
                publish(requestTopic, jsonPayload)
                
                // Ensure cleanup if the caller scope is cancelled.
                continuation.invokeOnCancellation {
                    pendingRequests.remove(requestId)
                }
            }
        }
    }

    /**
     * Subscribes to a topic. Subscriptions are tracked and restored across connections.
     */
    fun subscribe(topic: String) {
        subscriptions.add(topic)
        if (client?.isConnected == true) subscribeInternal(topic)
    }

    private fun subscribeInternal(topic: String) {
        try {
            client?.subscribe(topic, 1)
        } catch (e: Exception) {
            Log.e("MQTT", "Subscription failed for topic: $topic")
        }
    }

    /**
     * Publishes a message to the broker. Includes a small throttle to prevent
     * flood-crashing the backend during rapid UI interactions.
     */
    fun publish(topic: String, payload: String) {
        ioScope.launch {
            try {
                // Throttle: Small delay to stabilize rapid status toggles.
                kotlinx.coroutines.delay(50)
                if (client?.isConnected == true) {
                    val message = MqttMessage(payload.toByteArray()).apply { qos = 1 }
                    client?.publish(topic, message)
                }
            } catch (e: Exception) {
                Log.e("MQTT", "Publish failed on topic: $topic")
            }
        }
    }

    /**
     * Disconnects the MQTT client and cancels all active IO operations.
     */
    fun disconnect() {
        ioScope.launch {
            try {
                if (client?.isConnected == true) {
                    client?.disconnect()
                }
                client = null
                ioScope.cancel()
            } catch (e: Exception) {
                Log.e("MQTT", "Disconnect error: ${e.message}")
            }
        }
    }
}

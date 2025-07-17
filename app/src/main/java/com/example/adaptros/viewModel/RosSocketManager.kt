package com.example.adaptros.viewModel

import android.util.Log
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.json.JSONObject
import java.net.URI
import java.net.URISyntaxException

class RosSocketManager(
    private val onVideoKeyReceived: (Int) -> Unit  // this is a callback, will pass the videoKey to MainActivity when received
) {

    private lateinit var webSocketClient: WebSocketClient  // our websocket client to talk to ROS

    fun initRosConnection() {
        connectRosWebSocket()  // start the websocket connection
    }

    private fun connectRosWebSocket() {
        try {
            val serverUri = URI("ws://192.168.0.101:9090")  // replace this IP with your ROS master's IP

            webSocketClient = object : WebSocketClient(serverUri) {

                override fun onOpen(handshake: ServerHandshake?) {
                    Log.d("ROS", "WebSocket Connected")
                    subscribeToRosTopic()  // once connected, subscribe to the required ROS topic
                }

                override fun onMessage(message: String?) {
                    message?.let { handleRosSignal(it) }  // whenever message comes from ROS, handle it
                }

                override fun onClose(code: Int, reason: String?, remote: Boolean) {
                    Log.d("ROS", "WebSocket Closed: $reason")  // connection closed
                }

                override fun onError(ex: Exception?) {
                    Log.e("ROS", "WebSocket Error: ${ex?.message}")  // some error occurred
                }
            }

            webSocketClient.connect()  // trigger the connection

        } catch (e: URISyntaxException) {
            Log.e("ROS", "Invalid URI: ${e.message}")  // this happens if your ws:// URI format is wrong
        }
    }

    private fun subscribeToRosTopic() {
        if (webSocketClient.isOpen) {
            val subscribeMsg = JSONObject().apply {
                put("op", "subscribe")  // standard ROSBridge operation to subscribe
                put("topic", "/video_control")  // name of the topic we are listening to
                put("type", "std_msgs/Int32")  // message type, here it's Int wrapped in ROS std_msgs/Int32
            }
            webSocketClient.send(subscribeMsg.toString())  // send the subscription request to ROS
        }
    }

    private fun handleRosSignal(message: String) {
        try {
            val json = JSONObject(message)  // convert entire message string to JSON
            if (json.optString("topic") == "/video_control") {  // check if message is from our expected topic
                val msg = JSONObject(json.optString("msg"))  // extract the "msg" part of the JSON
                val key = msg.getInt("data")   // get the actual integer value sent from ROS

                Log.d("ROS", "Received videoKey: $key")

                onVideoKeyReceived(key)  // pass the key to MainActivity using callback
            }
        } catch (e: Exception) {
            Log.e("ROS", "Failed to parse ROS message: ${e.message}")  // in case the JSON is not as expected
        }
    }

    fun disconnect() {
        if (::webSocketClient.isInitialized && webSocketClient.isOpen) {
            webSocketClient.close()  // close the websocket properly when app is closing
        }
    }
}

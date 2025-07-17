package com.example.adaptros.views

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import com.example.adaptros.MyDeviceAdminReceiver
import com.example.adaptros.R
import com.example.adaptros.databinding.ActivityMainBinding
import com.example.adaptros.viewModel.RosSocketManager
import com.example.adaptros.viewModel.VideoViewModel

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var videoViewModel: VideoViewModel
    private lateinit var rosSocketManager: RosSocketManager  // manager to handle ROS connection and videoKeys

    private var tapCount = 0
    private var lastTapTime = 0L
    private var showState = 0
    private var hideState = 0

    private val videoPathMap = hashMapOf<Int, String>()  // stores videoKey -> filePath mapping for quick lookup

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        videoViewModel = ViewModelProvider(this).get(VideoViewModel::class.java)  // get ViewModel instance
        setupVideoObserver()  // observe DB for video list and update map

//        lockSystemUI()  // optional: lock system UI for kiosk mode
        setupSecretExitTap()  // hidden tap area to exit kiosk
        setupSecretBtn()  // hidden pattern to show/hide upload button
        playBGVideo(null)  // play default background video
        rosInit()  // initialize ROS connection
        uploadVideoBtnInit()  // setup upload button click listener
    }

    private fun rosInit() {
        rosSocketManager = RosSocketManager { videoKey ->  // pass callback, gets called when ROS sends videoKey
            handleRosVideoKey(videoKey)
        }
        rosSocketManager.initRosConnection()  // start WebSocket connection
    }

    private fun handleRosVideoKey(videoKey: Int) {
        val path = videoPathMap[videoKey]  // look up filePath using videoKey
        if (path != null) {
            playBGVideo(path)  // play corresponding video
            Toast.makeText(this, "Playing video for key: $videoKey", Toast.LENGTH_SHORT).show()
        } else {
            playBGVideo(null)  // fallback to default video if key not found
            Toast.makeText(this, "No video mapped for key: $videoKey", Toast.LENGTH_SHORT).show()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun lockSystemUI() {
        val devicePolicyManager = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val componentName = ComponentName(this, MyDeviceAdminReceiver::class.java)

        if (devicePolicyManager.isDeviceOwnerApp(packageName)) {
            devicePolicyManager.setLockTaskPackages(componentName, arrayOf(packageName))
            startLockTask()  // officially enter lock task mode
        } else {
            startLockTask()  // fallback: still try to lock
        }

        window.decorView.windowInsetsController?.let { controller ->
            controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())  // hide status and nav bars
            controller.systemBarsBehavior =
                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE  // allow swipe to temporarily show bars
        }
    }

    private fun setupSecretExitTap() {
        val tapZone = findViewById<View>(R.id.v_secretTopLeft)
        tapZone.setOnClickListener {
            val currentTime = System.currentTimeMillis()
            tapCount = if (currentTime - lastTapTime < 800) tapCount + 1 else 1  // detect rapid taps
            lastTapTime = currentTime

            if (tapCount >= 10) {
                tapCount = 0
                stopLockTask()
                finish()
                Toast.makeText(this, "Exiting lock mode", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupSecretBtn() {
        binding.vSecretBottomRight.setOnClickListener {
            showState = if (showState in 0..2) showState + 1 else 0
            hideState = if (hideState in 0..1) hideState + 1 else 0
        }

        binding.vSecretBottomLeft.setOnClickListener {
            showState = if (showState in 3..5) showState + 1 else 0
            if (showState == 6) {
                binding.btnUploadVideo.visibility = View.VISIBLE  // show upload button on correct pattern
                showState = 0
            }

            hideState = if (hideState in 2..3) hideState + 1 else 0
            if (hideState == 4) {
                binding.btnUploadVideo.visibility = View.GONE  // hide upload button on correct pattern
                hideState = 0
            }
        }
    }

    private fun playBGVideo(videoPath: String?) {
        val videoUri = if (videoPath.isNullOrEmpty()) {
            Uri.parse("android.resource://$packageName/${R.raw.bg_video_ideal}")  // play default video from raw
        } else {
            Uri.parse(videoPath)  // play selected video
        }

        binding.vvBackgroundVideo.setVideoURI(videoUri)
        binding.vvBackgroundVideo.setOnPreparedListener {
            it.isLooping = true
            it.setVolume(0f, 0f)  // mute the video
            binding.vvBackgroundVideo.start()
        }
    }

    private fun uploadVideoBtnInit() {
        binding.btnUploadVideo.setOnClickListener {
            val intent = Intent(this, UploadVideoActivity::class.java)  // open video upload screen
            startActivity(intent)
        }
    }

    private fun setupVideoObserver() {
        videoViewModel.videoList.observe(this) { list ->
            videoPathMap.clear()
            list.forEach { video ->
                videoPathMap[video.videoKey] = video.filePath  // populate map for quick video lookup using key
            }
        }
    }

    override fun onResume() {
        super.onResume()
        videoViewModel.loadAllVideos()  // reload videos when coming back to this screen
    }

    override fun onDestroy() {
        super.onDestroy()
        rosSocketManager.disconnect()  // properly close ROS WebSocket
    }
}

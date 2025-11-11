package com.example.trailquest.ui.challenge

import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import com.example.trailquest.R
import com.example.trailquest.data.Dao
import com.example.trailquest.model.Checkpoint
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions
import android.graphics.Color
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.PatternItem


class ChallengeDetailActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var map: GoogleMap
    private lateinit var dao: Dao

    private var challengeId: Long = -1L
    private var cps: List<Checkpoint> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_challenge_detail)

        dao = Dao(this)
        challengeId = intent.getLongExtra("challengeId", -1L)

        // Fallback to latest challenge if none provided
        if (challengeId == -1L) {
            val latest = dao.listChallenges().firstOrNull()
            if (latest != null) challengeId = latest.id
        }

        val frag =
            supportFragmentManager.findFragmentById(R.id.map_fragment_detail) as SupportMapFragment
        frag.getMapAsync(this)

        findViewById<Button>(R.id.btnBack).setOnClickListener {
            finish()
        }

        findViewById<Button>(R.id.btnStartChallenge).setOnClickListener {
            if (cps.isEmpty()) {
                Toast.makeText(this, "No checkpoints for this challenge.", Toast.LENGTH_SHORT).show()
            } else {
                val intent = android.content.Intent(this, ActiveChallengeActivity::class.java)
                    .putExtra("challengeId", challengeId)
                startActivity(intent)
            }
        }

        // NEW: Delete button with confirmation dialog
        findViewById<Button>(R.id.btnDelete).setOnClickListener {
            confirmDelete()
        }
    }

    override fun onMapReady(g: GoogleMap) {
        map = g

        val ch = dao.getChallenge(challengeId)
        if (ch == null) {
            Toast.makeText(this, "Challenge not found.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // Title & description
        findViewById<TextView>(R.id.tvTitle).text = ch.title
        findViewById<TextView>(R.id.tvDesc).text = ch.description

        // Banner
        val ivBanner = findViewById<ImageView>(R.id.ivBanner)
        ch.bannerUri?.let { stored ->
            try {
                if (stored.startsWith("/")) {
                    val bmp = android.graphics.BitmapFactory.decodeFile(stored)
                    if (bmp != null) ivBanner.setImageBitmap(bmp)
                } else {
                    ivBanner.setImageURI(Uri.parse(stored))
                }
            } catch (_: Exception) { }
        }

        // Intro video
        val videoView = findViewById<VideoView>(R.id.videoIntro)
        val videoContainer = findViewById<FrameLayout>(R.id.videoDetailContainer)

        ch.introVideoUri?.let { uriStr ->
            try {
                val controller = MediaController(this)
                controller.setAnchorView(videoContainer)
                videoView.setMediaController(controller)

                if (uriStr.startsWith("/")) {
                    videoView.setVideoPath(uriStr)
                } else {
                    videoView.setVideoURI(Uri.parse(uriStr))
                }

                videoView.setOnPreparedListener {
                    videoView.seekTo(1)
                }

                videoView.setOnErrorListener { _, _, _ ->
                    Toast.makeText(this, "Unable to play intro video.", Toast.LENGTH_SHORT).show()
                    true
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this, "Unable to play intro video.", Toast.LENGTH_SHORT).show()
            }
        }

        // Checkpoints & markers
        cps = dao.listCheckpoints(ch.id)
        cps.forEach { cp ->
            val ll = LatLng(cp.lat, cp.lng)
            val title = cp.title ?: "Checkpoint ${cp.ord + 1}"
            val snippet = cp.description ?: ""
            map.addMarker(
                MarkerOptions()
                    .position(ll)
                    .title(title)
                    .snippet(snippet)
            )
        }

        // Draw route line following checkpoint order
        if (cps.size >= 2) {
            val points = cps.map { LatLng(it.lat, it.lng) }

            val pattern: List<PatternItem> = listOf(
                Dash(40f),
                Gap(20f)
            )

            map.addPolyline(
                PolylineOptions()
                    .add(*points.toTypedArray())
                    .width(10f) // bold
                    .color(ContextCompat.getColor(this, R.color.polyline_color))
                    .pattern(pattern)
            )
        }


        focusMapOnCheckpoints()
    }

    private fun focusMapOnCheckpoints() {
        if (!::map.isInitialized || cps.isEmpty()) return

        if (cps.size == 1) {
            val only = cps[0]
            map.moveCamera(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(only.lat, only.lng),
                    16f
                )
            )
            return
        }

        val builder = LatLngBounds.Builder()
        cps.forEach { cp -> builder.include(LatLng(cp.lat, cp.lng)) }
        val bounds = builder.build()
        val padding = 80
        map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, padding))
    }

    private fun confirmDelete() {
        val id = challengeId
        if (id <= 0) {
            Toast.makeText(this, "Invalid challenge.", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Delete challenge")
            .setMessage("Are you sure you want to delete this challenge and all its checkpoints?")
            .setPositiveButton("Delete") { _, _ ->
                dao.deleteChallenge(id)
                Toast.makeText(this, "Challenge deleted.", Toast.LENGTH_SHORT).show()
                finish() // returns to MainActivity
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}

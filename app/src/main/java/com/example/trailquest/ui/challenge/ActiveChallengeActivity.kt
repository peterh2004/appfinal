package com.example.trailquest.ui.challenge

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresPermission
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.trailquest.R
import com.example.trailquest.data.Dao
import com.example.trailquest.model.Checkpoint
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.gms.tasks.CancellationTokenSource

class ActiveChallengeActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var map: GoogleMap
    private lateinit var dao: Dao

    private var challengeId: Long = -1L
    private var cps: List<Checkpoint> = emptyList()

    private lateinit var tvTitle: TextView
    private lateinit var tvProgress: TextView
    private lateinit var btnEnd: Button
    private lateinit var btnCheckpoint: Button

    private lateinit var fused: com.google.android.gms.location.FusedLocationProviderClient

    private val cpMarkers = mutableListOf<Marker>()
    private var fullRouteLine: Polyline? = null
    private var progressLine: Polyline? = null

    // index of last completed checkpoint; -1 = none
    private var completedIndex = -1

    // how close user must be to count (meters)
    private val CHECKPOINT_RADIUS_M = 40f

    // track if we already showed done dialog
    private var completionDialogShown = false

    // camera permission pipeline for completion photo
    private var pendingCameraAction: (() -> Unit)? = null

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val action = pendingCameraAction
            pendingCameraAction = null
            if (granted && action != null) {
                action()
            } else if (!granted) {
                Toast.makeText(this, "Camera permission denied.", Toast.LENGTH_SHORT).show()
            }
        }

    // take a simple completion photo (no storage requirements spec; we just confirm)
    private val captureCompletionPhoto =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp: Bitmap? ->
            if (bmp != null) {
                Toast.makeText(this, "Completion photo captured!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "No photo captured.", Toast.LENGTH_SHORT).show()
            }
            // After attempting photo, return to previous screen (Main via back stack)
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_active_challenge)

        dao = Dao(this)
        fused = LocationServices.getFusedLocationProviderClient(this)

        challengeId = intent.getLongExtra("challengeId", -1L)
        if (challengeId <= 0) {
            Toast.makeText(this, "Invalid challenge.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        tvTitle = findViewById(R.id.tvActiveTitle)
        tvProgress = findViewById(R.id.tvActiveProgress)
        btnEnd = findViewById(R.id.btnEndChallenge)
        btnCheckpoint = findViewById(R.id.btnCheckpoint)

        // End challenge: confirm + close (progress lost)
        btnEnd.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("End challenge?")
                .setMessage("Progress in this session will be lost. Are you sure you want to end the challenge?")
                .setPositiveButton("End") { _, _ -> finish() }
                .setNegativeButton("Cancel", null)
                .show()
        }

        // Checkpoint button: attempt to complete next CP
        btnCheckpoint.setOnClickListener {
            attemptCheckpoint()
        }

        val frag = supportFragmentManager
            .findFragmentById(R.id.map_fragment_active) as SupportMapFragment
        frag.getMapAsync(this)
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    override fun onMapReady(g: GoogleMap) {
        map = g
        map.uiSettings.isZoomControlsEnabled = true
        map.uiSettings.isMyLocationButtonEnabled = true

        val ch = dao.getChallenge(challengeId)
        if (ch == null) {
            Toast.makeText(this, "Challenge not found.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        tvTitle.text = ch.title

        cps = dao.listCheckpoints(ch.id)
        if (cps.isEmpty()) {
            Toast.makeText(this, "No checkpoints for this challenge.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // Add markers for all checkpoints
        cpMarkers.clear()
        cps.forEachIndexed { index, cp ->
            val pos = LatLng(cp.lat, cp.lng)
            val title = cp.title ?: "Checkpoint ${index + 1}"
            val snippet = cp.description ?: ""
            val marker = map.addMarker(
                MarkerOptions()
                    .position(pos)
                    .title(title)
                    .snippet(snippet)
            )
            if (marker != null) {
                cpMarkers.add(marker)
            }
        }

        // Full base route line
        if (cps.size >= 2) {
            val pts = cps.map { LatLng(it.lat, it.lng) }
            fullRouteLine = map.addPolyline(
                PolylineOptions()
                    .add(*pts.toTypedArray())
                    .width(10f)
                    .color(ContextCompat.getColor(this, R.color.polyline_color))
            )
        }

        // Focus near first checkpoint
        val first = cps.minByOrNull { it.ord } ?: cps.first()
        val firstLatLng = LatLng(first.lat, first.lng)
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(firstLatLng, 16f))

        enableMyLocation()
        checkStartProximity(first)
        updateProgressText()
    }

    private fun enableMyLocation() {
        if (hasLocationPermission()) {
            try { map.isMyLocationEnabled = true } catch (_: SecurityException) {}
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                401
            )
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    // Check at start: are we near the first checkpoint?
    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    private fun checkStartProximity(first: Checkpoint) {
        if (!hasLocationPermission()) return

        val token = CancellationTokenSource()
        fused.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, token.token)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    val dist = distanceMeters(
                        loc.latitude,
                        loc.longitude,
                        first.lat,
                        first.lng
                    )
                    if (dist > 100) { // some leeway
                        AlertDialog.Builder(this)
                            .setTitle("Too far from start")
                            .setMessage(
                                "You are ${dist.toInt()}m from the starting checkpoint. " +
                                        "Move closer to the start before beginning."
                            )
                            .setPositiveButton("OK") { _, _ -> finish() }
                            .setCancelable(false)
                            .show()
                    }
                }
            }
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    private fun attemptCheckpoint() {
        if (cps.isEmpty()) {
            Toast.makeText(this, "No checkpoints.", Toast.LENGTH_SHORT).show()
            return
        }

        val nextIndex = completedIndex + 1
        if (nextIndex >= cps.size) {
            // Already done; if dialog somehow not shown, show it now
            if (!completionDialogShown) showCompletionDialog()
            return
        }

        if (!hasLocationPermission()) {
            Toast.makeText(this, "Location permission required to check in.", Toast.LENGTH_SHORT).show()
            return
        }

        val target = cps[nextIndex]
        val token = CancellationTokenSource()

        fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token)
            .addOnSuccessListener { loc ->
                if (loc == null) {
                    Toast.makeText(this, "Unable to get current location.", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }

                val dist = distanceMeters(
                    loc.latitude,
                    loc.longitude,
                    target.lat,
                    target.lng
                )

                if (dist <= CHECKPOINT_RADIUS_M) {
                    // Mark checkpoint as completed
                    completedIndex = nextIndex
                    markCheckpointCompleted(completedIndex)
                    updateProgressPolyline()
                    updateProgressText()

                    if (completedIndex == cps.lastIndex) {
                        // Last checkpoint completed -> show blocking dialog
                        showCompletionDialog()
                    } else {
                        Toast.makeText(
                            this,
                            "Checkpoint ${completedIndex + 1} completed!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(
                        this,
                        "Move closer to checkpoint ${nextIndex + 1} (within ${CHECKPOINT_RADIUS_M.toInt()}m).",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .addOnFailureListener {
                Toast.makeText(this, "Unable to get current location.", Toast.LENGTH_SHORT).show()
            }
    }

    private fun markCheckpointCompleted(index: Int) {
        cpMarkers.getOrNull(index)?.setIcon(
            BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)
        )
    }

    private fun updateProgressPolyline() {
        // Clear old green line
        progressLine?.remove()
        progressLine = null

        if (completedIndex < 0 || cps.size < 2) return

        // Points from start -> last completed
        val completedPoints = cps.take(completedIndex + 1).map { LatLng(it.lat, it.lng) }
        if (completedPoints.size < 2) return

        progressLine = map.addPolyline(
            PolylineOptions()
                .add(*completedPoints.toTypedArray())
                .width(10f)
                .color(ContextCompat.getColor(this, android.R.color.holo_green_light))
        )
    }

    private fun updateProgressText() {
        val total = cps.size
        val done = (completedIndex + 1).coerceAtLeast(0).coerceAtMost(total)
        tvProgress.text = "Progress: $done / $total"
    }

    private fun distanceMeters(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): Float {
        val res = FloatArray(1)
        Location.distanceBetween(lat1, lng1, lat2, lng2, res)
        return res[0]
    }

    private fun showCompletionDialog() {
        if (completionDialogShown) return
        completionDialogShown = true

        // No more checkpoint presses
        btnCheckpoint.isEnabled = false

        AlertDialog.Builder(this)
            .setTitle("Challenge complete!")
            .setMessage("Congratulations! You’ve reached all checkpoints.\n\n" +
                    "Would you like to capture a completion photo?")
            .setCancelable(false) // cannot tap outside or back to dismiss
            .setPositiveButton("Capture Photo") { _, _ ->
                ensureCameraPermissionThenCapture()
            }
            .setNegativeButton("Back to Home") { _, _ ->
                // Just close this screen; MainActivity is under it in the stack
                finish()
            }
            .show()
    }

    private fun ensureCameraPermissionThenCapture() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            captureCompletionPhoto.launch(null)
        } else {
            pendingCameraAction = { captureCompletionPhoto.launch(null) }
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 401 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            enableMyLocation()
        }
    }
}

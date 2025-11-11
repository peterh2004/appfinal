package com.example.trailquest.ui.create

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.trailquest.R
import com.example.trailquest.data.Dao
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PatternItem
import com.google.android.gms.tasks.CancellationTokenSource
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions


// One in-memory draft per checkpoint while creating the challenge
data class CheckpointDraft(
    var lat: Double,
    var lng: Double,
    var title: String = "",
    var description: String = "",
    var photoPath: String? = null,
    var videoPath: String? = null
)

class CreateChallengeActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var map: GoogleMap
    private lateinit var ivBannerPreview: ImageView
    private lateinit var tvVideoStatus: TextView
    private lateinit var videoPreviewContainer: FrameLayout
    private lateinit var videoPreview: VideoView

    private val cps = mutableListOf<CheckpointDraft>()
    private val cpMarkers = mutableListOf<Marker>()
    private val cpCircles = mutableListOf<Circle>()
    private var routeLine: Polyline? = null


    private var bannerPath: String? = null
    private var videoPath: String? = null   // challenge-level intro video
    private val OTU = LatLng(43.9456, -78.8968)

    // Camera permission
    private var pendingCameraAction: (() -> Unit)? = null
    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                pendingCameraAction?.invoke()
            } else {
                Toast.makeText(this, "Camera permission is required for this action.", Toast.LENGTH_SHORT).show()
            }
            pendingCameraAction = null
        }

    private fun ensureCameraPermission(then: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            then()
        } else {
            pendingCameraAction = then
            requestCameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    // Banner from gallery
    private val pickBannerFromGallery =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                val path = copyImageUriToInternal(uri)
                if (path != null) {
                    bannerPath = path
                    ivBannerPreview.setImageBitmap(BitmapFactory.decodeFile(path))
                } else {
                    Toast.makeText(this, "Failed to load selected image.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    // Banner from camera
    private val captureBannerFromCamera =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp: Bitmap? ->
            if (bmp != null) {
                val path = saveBitmapToInternal(bmp)
                bannerPath = path
                ivBannerPreview.setImageBitmap(bmp)
            } else {
                Toast.makeText(this, "No photo captured.", Toast.LENGTH_SHORT).show()
            }
        }

    // Video from camera
    private val captureVideoFromCamera =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            if (res.resultCode == Activity.RESULT_OK) {
                val uri = res.data?.data
                if (uri != null) {
                    val path = copyVideoUriToInternal(uri)
                    if (path != null) {
                        videoPath = path
                        tvVideoStatus.text = "Intro video selected (camera)"
                        showVideoPreview(path)
                    } else {
                        Toast.makeText(this, "Failed to save recorded video.", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(this, "No video returned.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    // Video from gallery
    private val pickVideoFromGallery =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                val path = copyVideoUriToInternal(uri)
                if (path != null) {
                    videoPath = path
                    tvVideoStatus.text = "Intro video selected (gallery)"
                    showVideoPreview(path)
                } else {
                    Toast.makeText(this, "Failed to load selected video.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_challenge)

        ivBannerPreview = findViewById(R.id.ivBannerPreview)
        tvVideoStatus = findViewById(R.id.tvVideoStatus)
        videoPreviewContainer = findViewById(R.id.videoPreviewContainer)
        videoPreview = findViewById(R.id.videoPreview)

        val frag = supportFragmentManager
            .findFragmentById(R.id.map_fragment_create) as SupportMapFragment
        frag.getMapAsync(this)

        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnSave).setOnClickListener { saveChallenge() }

        ivBannerPreview.setOnClickListener { showBannerSourceDialog() }
        tvVideoStatus.setOnClickListener { showVideoSourceDialog() }
    }

    // Map setup
    override fun onMapReady(gmap: GoogleMap) {
        map = gmap
        map.uiSettings.isZoomControlsEnabled = true
        map.uiSettings.isMyLocationButtonEnabled = true

        if (hasLocationPermission()) {
            try { map.isMyLocationEnabled = true } catch (_: SecurityException) {}
            centerOnUserOrOtu()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                301
            )
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(OTU, 15f))
        }

        // Long press to add checkpoint
        map.setOnMapLongClickListener { ll ->
            addCheckpointAt(ll)
        }

        // Tap existing marker -> options: edit / delete
        map.setOnMarkerClickListener { marker ->
            val index = cpMarkers.indexOf(marker)
            if (index != -1) {
                showCheckpointOptionsDialog(index)
                true
            } else {
                false
            }
        }
    }

    // Add checkpoint+marker+circle+details
    private fun addCheckpointAt(ll: LatLng) {
        val index = cps.size
        val draft = CheckpointDraft(
            lat = ll.latitude,
            lng = ll.longitude,
            title = "Checkpoint ${index + 1}"
        )
        cps += draft

        val marker = map.addMarker(
            MarkerOptions()
                .position(ll)
                .title(draft.title)
        )!!
        cpMarkers += marker

        val circle = map.addCircle(
            CircleOptions()
                .center(ll)
                .radius(30.0)
                .strokeColor(0x66FF0000)
                .fillColor(0x22FF0000)
        )
        cpCircles += circle

        showCheckpointDetailsDialog(index)
        redrawRoute()

    }

    // Dialog to pick Edit/Delete for a checkpoint marker
    private fun showCheckpointOptionsDialog(index: Int) {
        val cp = cps[index]
        AlertDialog.Builder(this)
            .setTitle(cp.title.ifBlank { "Checkpoint ${index + 1}" })
            .setItems(arrayOf("Edit details", "Delete checkpoint", "Cancel")) { dialog, which ->
                when (which) {
                    0 -> showCheckpointDetailsDialog(index)
                    1 -> {
                        deleteCheckpointAt(index)
                        dialog.dismiss()
                    }
                    else -> dialog.dismiss()
                }
            }
            .show()
    }

    // Dialog to edit CP title/description
    private fun showCheckpointDetailsDialog(index: Int) {
        val cp = cps[index]

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 30, 40, 10)
        }

        val etTitle = EditText(this).apply {
            hint = "Checkpoint title"
            setText(cp.title.ifBlank { "Checkpoint ${index + 1}" })
        }
        val etDesc = EditText(this).apply {
            hint = "Checkpoint description"
            setText(cp.description)
        }

        layout.addView(etTitle)
        layout.addView(etDesc)

        AlertDialog.Builder(this)
            .setTitle("Checkpoint ${index + 1}")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                cp.title = etTitle.text.toString().ifBlank { "Checkpoint ${index + 1}" }
                cp.description = etDesc.text.toString()

                // Update marker title to match
                cpMarkers.getOrNull(index)?.title = cp.title
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // Remove CP + marker + circle, then renumber
    private fun deleteCheckpointAt(index: Int) {
        // Remove marker + circle from map
        cpMarkers.getOrNull(index)?.remove()
        cpMarkers.removeAt(index)

        cpCircles.getOrNull(index)?.remove()
        cpCircles.removeAt(index)

        // Remove from drafts
        cps.removeAt(index)

        // Renumber remaining checkpoints + marker titles
        cps.forEachIndexed { i, cp ->
            if (cp.title.startsWith("Checkpoint ")) {
                cp.title = "Checkpoint ${i + 1}"
            }
            cpMarkers.getOrNull(i)?.title = cp.title.ifBlank { "Checkpoint ${i + 1}" }
        }

        Toast.makeText(this, "Checkpoint deleted.", Toast.LENGTH_SHORT).show()
        redrawRoute()

    }

    private fun saveChallenge() {
        val title = findViewById<EditText>(R.id.etTitle).text.toString().trim()
        val desc = findViewById<EditText>(R.id.etDesc).text.toString().trim()

        if (title.isEmpty()) {
            Toast.makeText(this, "Please enter a title", Toast.LENGTH_SHORT).show(); return
        }
        if (cps.isEmpty()) {
            Toast.makeText(this, "Add at least one checkpoint (long-press on the map).", Toast.LENGTH_SHORT).show(); return
        }

        val dao = Dao(this)
        val chId = dao.insertChallenge(
            title = title,
            desc = desc,
            bannerUri = bannerPath,
            videoUri = videoPath
        )

        cps.forEachIndexed { index, cp ->
            dao.insertCheckpoint(
                challengeId = chId,
                lat = cp.lat,
                lng = cp.lng,
                radiusM = 30.0,
                ord = index,
                title = cp.title.ifBlank { "Checkpoint ${index + 1}" },
                description = cp.description,
                photoUri = cp.photoPath,
                videoUri = cp.videoPath
            )
        }

        Toast.makeText(this, "Challenge saved", Toast.LENGTH_SHORT).show()
        finish()
    }

    // Dialogs for banner & intro video

    private fun showBannerSourceDialog() {
        AlertDialog.Builder(this)
            .setTitle("Select banner image")
            .setItems(arrayOf("Camera", "Gallery")) { _, which ->
                when (which) {
                    0 -> ensureCameraPermission { captureBannerFromCamera.launch(null) }
                    1 -> pickBannerFromGallery.launch("image/*")
                }
            }.show()
    }

    private fun showVideoSourceDialog() {
        AlertDialog.Builder(this)
            .setTitle("Select intro video")
            .setItems(arrayOf("Camera", "Gallery")) { _, which ->
                when (which) {
                    0 -> ensureCameraPermission {
                        val intent = Intent(MediaStore.ACTION_VIDEO_CAPTURE)
                        captureVideoFromCamera.launch(intent)
                    }
                    1 -> pickVideoFromGallery.launch("video/*")
                }
            }.show()
    }

    // Location helpers

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    private fun centerOnUserOrOtu() {
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(OTU, 15f))
        if (!hasLocationPermission()) return

        val fused = LocationServices.getFusedLocationProviderClient(this)
        val token = CancellationTokenSource()
        fused.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, token.token)
            .addOnSuccessListener { cur ->
                if (cur != null && !isLikelyGoogleplex(cur.latitude, cur.longitude)) {
                    map.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng(cur.latitude, cur.longitude),
                            15f
                        )
                    )
                }
            }
    }

    private fun isLikelyGoogleplex(lat: Double, lng: Double) =
        abs(lat - 37.422) < 0.05 && abs(lng + 122.084) < 0.05

    override fun onRequestPermissionsResult(
        requestCode: Int,
        perms: Array<out String>,
        res: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, perms, res)
        if (requestCode == 301 && res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED) {
            if (hasLocationPermission()) {
                try { map.isMyLocationEnabled = true } catch (_: SecurityException) {}
                centerOnUserOrOtu()
            }
        }
    }

    // File helpers

    private fun saveBitmapToInternal(bmp: Bitmap): String {
        val filename = "banner_${System.currentTimeMillis()}.jpg"
        val file = File(filesDir, filename)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        return file.absolutePath
    }

    private fun copyImageUriToInternal(uri: Uri): String? =
        try {
            val input = contentResolver.openInputStream(uri) ?: return null
            val filename = "banner_${System.currentTimeMillis()}.jpg"
            val file = File(filesDir, filename)
            FileOutputStream(file).use { out ->
                input.copyTo(out)
            }
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace(); null
        }

    private fun copyVideoUriToInternal(uri: Uri): String? =
        try {
            val input = contentResolver.openInputStream(uri) ?: return null
            val filename = "intro_${System.currentTimeMillis()}.mp4"
            val file = File(filesDir, filename)
            FileOutputStream(file).use { out ->
                input.copyTo(out)
            }
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace(); null
        }

    private fun showVideoPreview(path: String) {
        videoPreviewContainer.visibility = View.VISIBLE

        val controller = MediaController(this)
        controller.setAnchorView(videoPreviewContainer)
        videoPreview.setMediaController(controller)

        if (path.startsWith("/")) {
            videoPreview.setVideoPath(path)
        } else {
            videoPreview.setVideoURI(Uri.parse(path))
        }

        videoPreview.setOnPreparedListener {
            videoPreview.seekTo(1) // show first frame
        }
    }

    private fun redrawRoute() {
        routeLine?.remove()
        routeLine = null

        if (cps.size < 2) return

        val points = cps.map { LatLng(it.lat, it.lng) }

        // Dashed pattern: 40px dash, 20px gap (tweak as you like)
        val pattern: List<PatternItem> = listOf(
            Dash(40f),
            Gap(20f)
        )

        routeLine = map.addPolyline(
            PolylineOptions()
                .add(*points.toTypedArray())
                .width(10f) // bold
                .color(ContextCompat.getColor(this, R.color.polyline_color))
                .pattern(pattern)
        )
    }



}

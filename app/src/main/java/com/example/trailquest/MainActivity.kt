package com.example.trailquest

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Bundle
import android.widget.Button
import androidx.annotation.RequiresPermission
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.trailquest.data.Dao
import com.example.trailquest.ui.challenge.ChallengeDetailActivity
import com.example.trailquest.ui.create.CreateChallengeActivity
import com.example.trailquest.ui.profile.ProfileActivity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.maps.model.MapStyleOptions


class MainActivity : AppCompatActivity(), OnMapReadyCallback {

    private val OTU = LatLng(43.9450, -78.8960) // Ontario Tech University (approx)
    private lateinit var map: GoogleMap

    // 👇 holds which challenge the user last tapped on the map
    private var selectedChallengeId: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val frag = supportFragmentManager.findFragmentById(R.id.map_fragment) as SupportMapFragment
        frag.getMapAsync(this)

        findViewById<Button>(R.id.btnCreate).setOnClickListener {
            startActivity(Intent(this, CreateChallengeActivity::class.java))
        }

        findViewById<Button>(R.id.btnJoin).setOnClickListener {
            val dao = Dao(this)

            // If the user tapped a marker, go to THAT challenge.
            // Otherwise, fall back to the latest challenge.
            val targetId = selectedChallengeId
                ?: dao.listChallenges().firstOrNull()?.id
                ?: return@setOnClickListener

            startActivity(
                Intent(this, ChallengeDetailActivity::class.java)
                    .putExtra("challengeId", targetId)
            )
        }

        findViewById<Button>(R.id.btnProfile).setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }
    }

    override fun onMapReady(g: GoogleMap) {
        map = g
        map.uiSettings.isMyLocationButtonEnabled = true

        if (hasLocationPermission()) {
            try { map.isMyLocationEnabled = true } catch (_: SecurityException) {}
            centerOnUserOrOtu()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                99
            )
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(OTU, 15f))
        }

        // When user taps a marker:
        // - show its info window (title/snippet)
        // - remember which challenge it belongs to
        map.setOnMarkerClickListener { marker ->
            val chId = extractChallengeId(marker)
            if (chId != null) {
                selectedChallengeId = chId
            }
            marker.showInfoWindow()
            true // consume event; no extra navigation
        }

        // IMPORTANT: do NOT set any setOnInfoWindowClickListener.

        loadMarkersFromDb()
    }

    override fun onResume() {
        super.onResume()
        if (::map.isInitialized) {
            map.clear()
            selectedChallengeId = null
            loadMarkersFromDb()
        }
    }

    /**
     * Home screen: show ONLY the first checkpoint for each challenge
     * (lowest ord) as a start marker.
     */
    private fun loadMarkersFromDb() {
        val dao = Dao(this)
        val challenges = dao.listChallenges()
        var firstCenter: LatLng? = null

        challenges.forEach { ch ->
            val cps = dao.listCheckpoints(ch.id)
            if (cps.isNotEmpty()) {
                val firstCp = cps.minByOrNull { it.ord } ?: cps.first()
                val ll = LatLng(firstCp.lat, firstCp.lng)

                val marker = map.addMarker(
                    MarkerOptions()
                        .position(ll)
                        .title(ch.title)
                        .snippet("Start of challenge")
                )

                // Tag marker with its challenge id so clicks can find it
                marker?.tag = ch.id

                if (firstCenter == null) firstCenter = ll
            }
        }

        firstCenter?.let {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(it, 14f))
        }
    }

    private fun extractChallengeId(marker: Marker): Long? {
        return when (val tag = marker.tag) {
            is Long -> tag
            is Int -> tag.toLong()
            is String -> tag.toLongOrNull()
            else -> null
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    private fun centerOnUserOrOtu() {
        val fused = LocationServices.getFusedLocationProviderClient(this)
        try {
            if (!hasLocationPermission()) {
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(OTU, 17f))
                return
            }
            fused.lastLocation.addOnSuccessListener @androidx.annotation.RequiresPermission(anyOf = [android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION]) { loc ->
                if (loc != null) {
                    map.moveCamera(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng(loc.latitude, loc.longitude),
                            17f
                        )
                    )
                } else {
                    val token = CancellationTokenSource()
                    fused.getCurrentLocation(
                        Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                        token.token
                    ).addOnSuccessListener { cur ->
                        val tgt = if (cur != null)
                            LatLng(cur.latitude, cur.longitude)
                        else OTU
                        map.moveCamera(
                            CameraUpdateFactory.newLatLngZoom(
                                tgt,
                                17f
                            )
                        )
                    }.addOnFailureListener {
                        map.moveCamera(
                            CameraUpdateFactory.newLatLngZoom(
                                OTU,
                                17f
                            )
                        )
                    }
                }
            }.addOnFailureListener {
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(OTU, 17f))
            }
        } catch (_: SecurityException) {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(OTU, 17f))
        }
    }

    @RequiresPermission(anyOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    private fun ensureBlueDotIfPermitted() {
        if (hasLocationPermission()) {
            try { map.isMyLocationEnabled = true } catch (_: SecurityException) {}
        }
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    override fun onRequestPermissionsResult(
        code: Int,
        perms: Array<out String>,
        res: IntArray
    ) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 99 && res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED) {
            ensureBlueDotIfPermitted()
            centerOnUserOrOtu()
        }
    }
}

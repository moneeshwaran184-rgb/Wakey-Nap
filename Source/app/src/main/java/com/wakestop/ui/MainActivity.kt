package com.wakestop.ui

import android.app.NotificationManager
import android.location.LocationManager
import android.media.AudioManager
import android.media.AudioAttributes
import androidx.core.app.NotificationManagerCompat
import androidx.core.location.LocationManagerCompat
import com.wakestop.data.TripStore
import org.osmdroid.views.overlay.CopyrightOverlay
import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.animation.ValueAnimator
import android.graphics.Color
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.provider.Settings
import android.os.PowerManager
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.wakestop.R
import com.wakestop.data.DestinationRepository
import com.wakestop.data.DestinationTarget
import com.wakestop.databinding.ActivityMainBinding
import com.wakestop.service.WakeStopTrackingService
import com.wakestop.util.DistanceUtils
import org.json.JSONArray
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import com.wakestop.util.India
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repo: DestinationRepository
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var destinationPoint = GeoPoint(28.6139, 77.2090) // Default: New Delhi / Central
    private var destinationName = "Choose a destination"
    private var destinationSelected = false
    @Volatile private var searchVersion = 0
    private val addressWorker = Executors.newSingleThreadExecutor()
    private val addresses by lazy { AddressSearch(applicationContext) }
    private var addressTask: Runnable? = null
    private var currentHits = emptyList<SearchSuggestion>()
    private val placeWorker = Executors.newSingleThreadExecutor()
    private val places = PlaceIndex { assets.open(it) }
    private var searchInFlight = false
    private var lastSearchAt = 0L
    private val searchCache = mutableMapOf<String, List<SearchSuggestion>>()
    private var selectedRadiusMeters = 600.0
    private var customSoundUri: Uri? = null
    private var selectedSoundName = "System alarm (offline fallback)"

    private var previewMediaPlayer: MediaPlayer? = null
    private var isPreviewingSound = false

    private var destMarker: Marker? = null
    private val zone = RangeOverlay(true)
    private var radiusMotion: ValueAnimator? = null
    private var userMarker: Marker? = null
    private val halo = RangeOverlay(false)
    private var positionAnimator: ValueAnimator? = null

    private lateinit var bottomSheetBehavior: BottomSheetBehavior<View>
    private val backgroundExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val searchHandler = Handler(Looper.getMainLooper())
    private var searchRunnable: Runnable? = null
    private lateinit var suggestionAdapter: SearchSuggestionAdapter
    // Only the resumed screen owns map updates. Trip monitoring belongs to the service.
    private var mapResumed = false
    private var continuousLocationCallback: LocationCallback? = null

    private val locationUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == WakeStopTrackingService.BROADCAST_LOCATION_UPDATE) {
                val distance = intent.getDoubleExtra(WakeStopTrackingService.EXTRA_DISTANCE, 0.0)
                val eta = intent.getIntExtra(WakeStopTrackingService.EXTRA_ETA, 0)
                val lat = intent.getDoubleExtra(WakeStopTrackingService.EXTRA_LATITUDE, 0.0)
                val lon = intent.getDoubleExtra(WakeStopTrackingService.EXTRA_LONGITUDE, 0.0)

                // Update moving passenger marker on map continuously
                if (TripStore(this@MainActivity).id == null) return
                if (lat.isFinite() && lon.isFinite()) {
                    updateLiveUserPosition(GeoPoint(lat, lon), intent.getFloatExtra("accuracy", 0f))
                }
                if (binding.cardActiveTrip.visibility != View.VISIBLE) syncTripUI()
                binding.btnSnoozeRadius.visibility = if (TripStore(this@MainActivity).ringing) View.VISIBLE else View.GONE
                updateActiveTripUI(distance, eta)
                binding.tvActiveEta.text = "GPS ±${halo.meters.toInt()} m"
            }
        }
    }

    private val tripPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        if (granted) checkPrerequisitesAndStartTrip()
        else Toast.makeText(this, "Trip not started. Allow precise location and notifications in Settings.", Toast.LENGTH_LONG).show()
    }

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val fineLocationGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fineLocationGranted) {
            fetchCurrentLocationAndCenter()
            startContinuousLiveLocationTracking()
        } else {
            Toast.makeText(this, "Location permission is required to calculate your distance.", Toast.LENGTH_LONG).show()
        }
    }

    private val pickAudioLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                Toast.makeText(this, "Cannot retain access to this file. Choose another audio file.", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            customSoundUri = uri
            selectedSoundName = "Custom Audio File"
            binding.tvSoundName.text = selectedSoundName
            repo.saveLastSound(selectedSoundName, uri.toString())
            Toast.makeText(this, "Custom alarm tone loaded!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize OSMDroid configuration
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = "WakeyNap/1.1 (${packageName})"

        binding = ActivityMainBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)
        val baseLeft = binding.root.paddingLeft
        val baseTop = binding.root.paddingTop
        val baseRight = binding.root.paddingRight
        val baseBottom = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(baseLeft + bars.left, baseTop + bars.top, baseRight + bars.right, baseBottom + bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        repo = DestinationRepository(this)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        selectedRadiusMeters = repo.getLastRadius().coerceIn(100.0, 3000.0)
        selectedSoundName = repo.getLastSoundName()
        repo.getLastSoundUri()?.let { customSoundUri = Uri.parse(it) }

        savedInstanceState?.let {
            destinationSelected = it.getBoolean("destination_selected")
            destinationName = it.getString("destination_name", destinationName)
            destinationPoint = GeoPoint(it.getDouble("destination_lat", destinationPoint.latitude), it.getDouble("destination_lon", destinationPoint.longitude))
        }
        backgroundExecutor.execute { India.get(applicationContext) }
        binding.tvTrustBadge.setOnClickListener {
            val prefs = getSharedPreferences("theme", MODE_PRIVATE)
            val modes = intArrayOf(1, 2, -1)
            val selected = modes.indexOf(prefs.getInt("mode", 1))
            AlertDialog.Builder(this).setTitle("Wakey Nap settings")
                .setSingleChoiceItems(arrayOf("Light mode", "Dark mode", "Follow system"), selected) { dialog, index ->
                    dialog.dismiss()
                    val mode = modes[index]
                    prefs.edit().putInt("mode", mode).apply()
                    androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(mode)
                }
                .setNeutralButton("Alarm volume") { _, _ -> startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
                .setNegativeButton("App permissions") { _, _ ->
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
                .setPositiveButton("Done", null).show()
        }
        setupMap()
        setupBottomSheet()
        setupRadiusControls()
        setupDestinationSearch()
        setupSavedPlaces()
        setupAudioPicker()
        setupTripButtons()
        checkAndRequestPermissions()

        syncTripUI()
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
        mapResumed = true
        syncTripUI()
        // A visible Activity may safely resume a persisted trip after process loss.
        if (TripStore(this@MainActivity).target() != null && !WakeStopTrackingService.isServiceRunning &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            runCatching { ContextCompat.startForegroundService(this, Intent(this, WakeStopTrackingService::class.java)) }
        }
        startContinuousLiveLocationTracking()
        val filter = IntentFilter(WakeStopTrackingService.BROADCAST_LOCATION_UPDATE)
        ContextCompat.registerReceiver(this, locationUpdateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onPause() {
        mapResumed = false
        super.onPause()
        radiusMotion?.end()
        binding.mapView.onPause()
        try {
            unregisterReceiver(locationUpdateReceiver)
        } catch (e: Exception) {
            // receiver not registered
        }
        stopSoundPreview()
        continuousLocationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
        continuousLocationCallback = null
        positionAnimator?.cancel()
    }

    private fun syncTripUI() {
        val target = TripStore(this@MainActivity).target()
        if (target != null) {
            destinationPoint = GeoPoint(target.latitude, target.longitude)
            destinationName = target.name
            destinationSelected = true
            selectedRadiusMeters = target.radiusMeters
            destMarker?.position = destinationPoint
            destMarker?.title = destinationName
            drawRadiusCircle()
        }
        showActiveTripCard(target != null)
        binding.btnSnoozeRadius.visibility = if (TripStore(this@MainActivity).ringing) View.VISIBLE else View.GONE
        destMarker?.isDraggable = target == null
    }

    private fun setupMap() {
        val map = binding.mapView
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.overlayManager.tilesOverlay.setColorFilter(android.graphics.ColorMatrixColorFilter(
            android.graphics.ColorMatrix().apply { setSaturation(0.54f) }))
        map.setMultiTouchControls(true)
        map.zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        map.setMapCenterOffset(0, (-117 * resources.displayMetrics.density).toInt())
        map.controller.setZoom(15.5)
        map.controller.setCenter(destinationPoint)

        // Map Click Receiver: Tap anywhere to set destination pin
        val mapEventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                p?.let { updateDestinationLocation(it, "Dropped Destination Pin") }
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean = false
        })
        map.overlays.add(mapEventsOverlay)
        map.overlays.add(zone)
        map.overlays.add(halo)


        // Add initial destination marker
        destMarker = Marker(map).apply {
            position = destinationPoint
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = destinationName
            icon = ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_pin)
            isDraggable = true
            setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                override fun onMarkerDrag(marker: Marker?) {}
                override fun onMarkerDragEnd(marker: Marker?) {
                    marker?.position?.let {
                        updateDestinationLocation(it, "Custom Pin Location")
                    }
                }
                override fun onMarkerDragStart(marker: Marker?) {}
            })
        }
        map.overlays.add(destMarker)

        // Recenter button
        binding.btnRecenter.setOnClickListener {
            fetchCurrentLocationAndCenter(true)
        }

        drawRadiusCircle()
    }

    private fun setupBottomSheet() {
        bottomSheetBehavior = BottomSheetBehavior.from(binding.tripSheet)
        binding.toggleSheet.setOnClickListener {
            hideKeyboard()
            binding.etSearchDestination.clearFocus()
            bottomSheetBehavior.state = if (bottomSheetBehavior.state == BottomSheetBehavior.STATE_EXPANDED)
                BottomSheetBehavior.STATE_COLLAPSED else BottomSheetBehavior.STATE_EXPANDED
        }
        bottomSheetBehavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onSlide(bottomSheet: View, slideOffset: Float) = Unit
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                if (newState == BottomSheetBehavior.STATE_EXPANDED) binding.toggleSheet.text = "Show map  ↓"
                if (newState == BottomSheetBehavior.STATE_COLLAPSED) {
                    binding.toggleSheet.text = "Radius and sound  ↑"
                    binding.bottomSheet.scrollTo(0, 0)
                }
            }
        })
        binding.rootCoordinator.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            val peek = minOf((328 * resources.displayMetrics.density).toInt(), (view.height * .48f).toInt())
            if (peek > 0 && bottomSheetBehavior.peekHeight != peek) {
                bottomSheetBehavior.peekHeight = peek
                binding.mapView.setMapCenterOffset(0, -peek / 2 + (36 * resources.displayMetrics.density).toInt())
            }
        }
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
    }

    private fun setupRadiusControls() {
        updateRadiusUI(selectedRadiusMeters)

        binding.btnRadius200.setOnClickListener { updateRadius(200.0) }
        binding.btnRadius500.setOnClickListener { updateRadius(500.0) }
        binding.btnRadius600.setOnClickListener { updateRadius(600.0) }
        binding.btnRadius1000.setOnClickListener { updateRadius(1000.0) }

        binding.sliderRadius.value = selectedRadiusMeters.toFloat()
        binding.sliderRadius.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                updateRadius(value.toDouble())
            }
        }
    }

    private fun updateRadius(radiusMeters: Double) {
        selectedRadiusMeters = radiusMeters
        repo.saveLastRadius(radiusMeters)
        updateRadiusUI(radiusMeters)
        drawRadiusCircle()
    }

    private fun updateRadiusUI(radius: Double) {
        binding.tvRadiusDisplay.text = DistanceUtils.formatDistance(radius)
        binding.btnStartTrip.text = "Start trip  •  ${DistanceUtils.formatDistance(radius)}"
        binding.sliderRadius.value = radius.toFloat()

        // Highlight active preset button
        val is200 = (radius == 200.0)
        val is500 = (radius == 500.0)
        val is600 = (radius == 600.0)
        val is1000 = (radius == 1000.0)

        setChipState(binding.btnRadius200, is200)
        setChipState(binding.btnRadius500, is500)
        setChipState(binding.btnRadius600, is600)
        setChipState(binding.btnRadius1000, is1000)
    }

    private fun setChipState(view: View, selected: Boolean) {
        (view as android.widget.TextView).setTextColor(if (selected) Color.WHITE else getColor(R.color.text_primary))
        if (selected && !view.isSelected && ValueAnimator.areAnimatorsEnabled()) {
            view.scaleX = .92f
            view.scaleY = .92f
            view.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(android.view.animation.OvershootInterpolator()).start()
        }
        view.isSelected = selected
        view.background = ContextCompat.getDrawable(
            this,
            if (selected) R.drawable.bg_pill_selected else R.drawable.bg_pill_unselected
        )
    }

    private fun drawRadiusCircle() {
        val map = binding.mapView
        zone.center = destinationPoint
        destMarker?.isEnabled = destinationSelected
        val end = if (destinationSelected) selectedRadiusMeters.toFloat() else 0f
        radiusMotion?.cancel()
        if (map.isShown && !binding.sliderRadius.isPressed && ValueAnimator.areAnimatorsEnabled() && zone.meters != end) {
            radiusMotion = ValueAnimator.ofFloat(zone.meters, end).apply {
                duration = 240
                addUpdateListener { zone.meters = it.animatedValue as Float; map.postInvalidateOnAnimation() }
                start()
            }
        } else { zone.meters = end; map.invalidate() }
    }

    private fun updateDestinationLocation(point: GeoPoint, name: String) {
        if (TripStore(this@MainActivity).target() != null) {
            Toast.makeText(this, "Cancel the active trip before changing its destination.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!India.get(this).contains(point.latitude, point.longitude)) {
            destMarker?.position = destinationPoint
            Toast.makeText(this, "Choose a destination in India", Toast.LENGTH_SHORT).show()
            return
        }
        destinationSelected = true
        destinationPoint = point
        destinationName = name
        binding.tvDestinationDetails.text = "Selected • $name"
        destMarker?.position = point
        destMarker?.title = name
        drawRadiusCircle()
        binding.mapView.controller.animateTo(point)
        binding.btnStartTrip.text = "Start trip  •  ${DistanceUtils.formatDistance(selectedRadiusMeters)}"
        hideKeyboard()
        binding.etSearchDestination.clearFocus()
        hideSuggestions()
        binding.bottomSheet.smoothScrollTo(0,0)
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
    }

    private fun setupDestinationSearch() {
        suggestionAdapter = SearchSuggestionAdapter { suggestion ->
            val point = GeoPoint(suggestion.latitude, suggestion.longitude)
            updateDestinationLocation(point, suggestion.title)
            binding.etSearchDestination.setText(suggestion.title)
            hideSuggestions()
            hideKeyboard()
        }

        binding.rvSearchSuggestions.layoutManager = LinearLayoutManager(this)
        binding.rvSearchSuggestions.adapter = suggestionAdapter

        binding.btnClearSearch.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
        binding.btnClearSearch.setOnClickListener {
            binding.etSearchDestination.setText("")
            hideSuggestions()
        }

        binding.etSearchDestination.setOnFocusChangeListener { _, focused ->
            if (focused) bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
        binding.tvRadiusDisplay.setOnClickListener { bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED }
        binding.etSearchDestination.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim().orEmpty()
                binding.btnClearSearch.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE

                searchRunnable?.let { searchHandler.removeCallbacks(it) }

                addressTask?.let { searchHandler.removeCallbacks(it) }
                currentHits = emptyList()
                val version = ++searchVersion
                hideSuggestions()
                if (query.length >= 2 && binding.etSearchDestination.hasFocus()) {
                    val center = binding.mapView.mapCenter
                    val lat = center.latitude
                    val lon = center.longitude
                    var offline = emptyList<SearchSuggestion>()
                    var online = emptyList<SearchSuggestion>()
                    fun refresh() {
                        if (version != searchVersion || isDestroyed || isFinishing || !binding.etSearchDestination.hasFocus()) return
                        currentHits = mergePlaces(query, offline, online)
                        renderSearchResults(query, currentHits)
                        binding.tvSearchEmptyState.text = "Try adding a locality or city, or press Search."
                    }
                    if (query.length >= 3) {
                        addressTask = Runnable {
                            addressWorker.execute {
                                if (version != searchVersion) return@execute
                                val matches = runCatching { addresses.find(query, lat, lon) }.getOrDefault(emptyList())
                                runOnUiThread {
                                    online = matches
                                    refresh()
                                }
                            }
                        }.also { searchHandler.postDelayed(it, 650) }
                    }
                    searchRunnable = Runnable {
                        placeWorker.execute {
                            if (version != searchVersion) return@execute
                            val hits = try {
                                places.find(query, lat, lon, India.get(applicationContext)::contains)
                            } catch (_: java.io.IOException) { emptyList() }
                            runOnUiThread {
                                offline = hits
                                refresh()
                            }
                        }
                    }.also { searchHandler.postDelayed(it, 220) }
                }

            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.etSearchDestination.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                val query = v.text.toString().trim()
                if (query.isNotEmpty()) {
                    performDestinationSearch(query)
                    hideKeyboard()
                }
                true
            } else {
                false
            }
        }
    }

    private fun showSearchLoading() {
        binding.layoutSuggestionsContainer.visibility = View.VISIBLE
        binding.layoutSearchLoading.visibility = View.VISIBLE
        binding.tvSearchEmptyState.visibility = View.GONE
        binding.rvSearchSuggestions.visibility = View.GONE
        binding.searchProgress.visibility = View.VISIBLE
    }

    private fun hideSuggestions() {
        binding.layoutSuggestionsContainer.visibility = View.GONE
        binding.layoutSearchLoading.visibility = View.GONE
        binding.tvSearchEmptyState.visibility = View.GONE
        binding.searchProgress.visibility = View.GONE
        suggestionAdapter.updateList(emptyList())
    }

    private fun renderSearchResults(query: String, results: List<SearchSuggestion>) {
        binding.layoutSuggestionsContainer.visibility = View.VISIBLE
        binding.searchProgress.visibility = View.GONE
        binding.layoutSearchLoading.visibility = View.GONE
        binding.rvSearchSuggestions.visibility = if (results.isEmpty()) View.GONE else View.VISIBLE
        binding.tvSearchEmptyState.visibility = if (results.isEmpty()) View.VISIBLE else View.GONE
        binding.tvSearchEmptyState.text = "No results for '$query'. Try another name or tap the map."
        suggestionAdapter.updateList(results)
    }

    private fun performDestinationSearch(query: String) {
        if (query.length < 2 || searchInFlight) return
        searchRunnable?.let { searchHandler.removeCallbacks(it) }
        searchVersion++
        addressTask?.let { searchHandler.removeCallbacks(it) }
        val previous = currentHits
        searchCache[query.lowercase()]?.let { renderSearchResults(query, mergePlaces(query, previous, it)); return }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSearchAt < 1100) {
            Toast.makeText(this, "Please wait a moment before searching again.", Toast.LENGTH_SHORT).show()
            return
        }
        lastSearchAt = now
        val version = ++searchVersion
        searchInFlight = true
        showSearchLoading()
        backgroundExecutor.execute {
            var conn: HttpURLConnection? = null
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                conn = URL("https://nominatim.openstreetmap.org/search?q=$encoded&countrycodes=in&format=json&limit=5").openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", "WakeyNap/1.1 (Android; com.wakestop)")
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                check(conn.responseCode == 200) { "Search unavailable" }
                val response = conn.inputStream.bufferedReader().use { it.readText() }
                val array = JSONArray(response)
                val results = (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    val parts = item.getString("display_name").split(",")
                    SearchSuggestion(parts.first().trim(), parts.drop(1).take(3).joinToString(", ") { it.trim() },
                        item.getDouble("lat"), item.getDouble("lon"))
                }.filter { India.get(this).contains(it.latitude, it.longitude) }
                runOnUiThread {
                    searchInFlight = false
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    if (searchCache.size >= 30) searchCache.clear()
                    searchCache[query.lowercase()] = results
                    if (version == searchVersion) renderSearchResults(query, mergePlaces(query, previous, results))
                }
            } catch (_: Exception) {
                runOnUiThread {
                    searchInFlight = false
                    if (isDestroyed || isFinishing || version != searchVersion) return@runOnUiThread
                    renderSearchResults(query, previous)
                    binding.tvSearchEmptyState.text = "Search unavailable. Check your connection or select a pin on the map."
                }
            } finally { conn?.disconnect() }
        }
    }

    private fun setupSavedPlaces() {
        listOf(binding.chipHome to "home", binding.chipOffice to "office", binding.chipCollege to "college").forEach { (view, id) ->
            view.setOnClickListener {
                val place = repo.getSavedPlaces().firstOrNull { it.id == id }
                if (place == null) Toast.makeText(this, "Select a destination, then long-press this button to save it.", Toast.LENGTH_LONG).show()
                else {
                    updateDestinationLocation(GeoPoint(place.latitude, place.longitude), place.title)
                    binding.etSearchDestination.setText(place.title)
                }
            }
            view.setOnLongClickListener {
                if (destinationSelected) {
                    repo.saveCustomPlace(id, destinationName, destinationPoint.latitude, destinationPoint.longitude)
                    Toast.makeText(this, "Saved $destinationName as $id", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "Choose a destination first.", Toast.LENGTH_SHORT).show()
                true
            }
        }
    }

    private fun setupAudioPicker() {
        binding.tvSoundName.text = selectedSoundName

        binding.btnPickCustomSound.setOnClickListener {
            pickAudioLauncher.launch(arrayOf("audio/*"))
        }

        binding.tvSoundName.setOnLongClickListener {
            customSoundUri = null
            selectedSoundName = "System alarm (offline fallback)"
            repo.saveLastSound(selectedSoundName, null)
            binding.tvSoundName.text = selectedSoundName
            true
        }
        binding.btnTestSound.setOnClickListener {
            if (isPreviewingSound) {
                stopSoundPreview()
            } else {
                startSoundPreview()
            }
        }
    }

    private fun startSoundPreview() {
        try {
            val uri = customSoundUri ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: Uri.parse("android.resource://$packageName/${R.raw.wakeup}")
            previewMediaPlayer = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                setDataSource(this@MainActivity, uri)
                setOnPreparedListener { if (previewMediaPlayer === it) it.start() }
                setOnCompletionListener { stopSoundPreview() }
                setOnErrorListener { _, _, _ -> stopSoundPreview(); true }
                prepareAsync()
            }
            isPreviewingSound = true
            binding.btnTestSound.text = getString(R.string.stop_preview)
        } catch (e: Exception) {
            stopSoundPreview()
            Toast.makeText(this, "Could not preview audio. Long-press the tone name to reset it.", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopSoundPreview() {
        try {
            previewMediaPlayer?.release()
            previewMediaPlayer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
        isPreviewingSound = false
        binding.btnTestSound.text = getString(R.string.test_sound)
    }

    private fun setupTripButtons() {
        binding.btnStartTrip.setOnClickListener {
            checkPrerequisitesAndStartTrip()
        }

        binding.btnCancelTrip.setOnClickListener {
            stopTripSession()
        }

        binding.btnSnoozeRadius.setOnClickListener {
            if (TripStore(this@MainActivity).ringing) startActivity(Intent(this, AlarmActivity::class.java))
        }
    }

    private fun checkPrerequisitesAndStartTrip() {
        if (!destinationSelected || !India.get(this).contains(destinationPoint.latitude, destinationPoint.longitude)) {
            Toast.makeText(this, "Search and select a destination, or tap a location on the map.", Toast.LENGTH_LONG).show()
            return
        }
        if (TripStore(this@MainActivity).target() != null) { syncTripUI(); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
            val required = mutableListOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) required.add(Manifest.permission.POST_NOTIFICATIONS)
            tripPermissions.launch(required.toTypedArray())
            return
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled() ||
            nm.getNotificationChannel(WakeStopTrackingService.ALARM_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
            AlertDialog.Builder(this).setTitle("Enable alarm notifications")
                .setMessage("Notifications are disabled. Enable them before starting a journey.")
                .setPositiveButton("Settings") { _, _ -> startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }
                .setNegativeButton("Cancel", null).show(); return
        }
        if (!LocationManagerCompat.isLocationEnabled(getSystemService(LocationManager::class.java))) {
            AlertDialog.Builder(this).setTitle("Turn on location")
                .setMessage("GPS must be enabled to detect your arrival.")
                .setPositiveButton("Settings") { _, _ -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                .setNegativeButton("Cancel", null).show(); return
        }
        if (getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            Toast.makeText(this, "Alarm volume is zero. Raise it in Sound settings and test your tone.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)); return
        }
        startTripSession()
    }

    private fun startTripSession() {
        stopSoundPreview()

        val target = DestinationTarget(
            name = destinationName,
            latitude = destinationPoint.latitude,
            longitude = destinationPoint.longitude,
            radiusMeters = selectedRadiusMeters,
            soundUri = customSoundUri?.toString(),
            soundName = selectedSoundName
        )

        val serviceIntent = Intent(this, WakeStopTrackingService::class.java).apply {
            action = WakeStopTrackingService.ACTION_START
            putExtra(WakeStopTrackingService.EXTRA_DESTINATION, target)
        }
        try {
            ContextCompat.startForegroundService(this, serviceIntent)
            continuousLocationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
            continuousLocationCallback = null
            showActiveTripCard(true)
            Toast.makeText(this, "Trip starting. Check the tracking notification for GPS status.", Toast.LENGTH_LONG).show()
        } catch (_: RuntimeException) {
            Toast.makeText(this, "Android could not start tracking. Check app permissions.", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopTripSession() {
        val serviceIntent = Intent(this, WakeStopTrackingService::class.java).apply {
            action = WakeStopTrackingService.ACTION_STOP
        }
        startService(serviceIntent)
        showActiveTripCard(false)
        mainHandler.postDelayed({ if (!isDestroyed) { syncTripUI(); startContinuousLiveLocationTracking() } }, 300)
        Toast.makeText(this, "Trip cancelled.", Toast.LENGTH_SHORT).show()
    }

    private fun showActiveTripCard(active: Boolean) {
        binding.footer.visibility = if (active) View.GONE else View.VISIBLE
        if (active) {
            binding.tripSheet.visibility = View.GONE
            binding.cardActiveTrip.visibility = View.VISIBLE
            binding.tvActiveDestination.text = "Heading to $destinationName"
            binding.tvActiveDistance.text = "Waiting for GPS • Wake-up at ${DistanceUtils.formatDistance(selectedRadiusMeters)}"
        } else {
            binding.cardActiveTrip.visibility = View.GONE
            binding.tripSheet.visibility = View.VISIBLE
            bottomSheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
        }
    }

    private fun updateActiveTripUI(distanceMeters: Double, etaMinutes: Int) {
        binding.tvActiveDistance.text = "${DistanceUtils.formatDistance(distanceMeters)} remaining • Wake-up at ${DistanceUtils.formatDistance(selectedRadiusMeters)}"


        // Dynamic progress calculation
        val maxDist = maxOf(selectedRadiusMeters * 3, distanceMeters)
        val progress = ((1.0 - (distanceMeters - selectedRadiusMeters) / maxDist) * 100).toInt().coerceIn(5, 95)
        binding.progressTrip.progress = progress
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isNotEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Welcome to Wakey Nap")
                .setMessage("Wakey Nap uses location during your trip to detect your selected arrival radius. Allow precise location and notifications. GPS reception and phone power settings affect reliability.")
                .setPositiveButton("Grant Permissions") { _, _ ->
                    requestPermissionsLauncher.launch(missing.toTypedArray())
                }
                .setNegativeButton("Later", null)
                .show()
        } else {
            fetchCurrentLocationAndCenter()
            startContinuousLiveLocationTracking()
        }
    }

    private fun fetchCurrentLocationAndCenter(userRequested: Boolean = false) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.lastLocation.addOnSuccessListener(this) { loc ->
                if (!mapResumed || isFinishing || isDestroyed) return@addOnSuccessListener
                loc?.let {
                    val userPoint = GeoPoint(it.latitude, it.longitude)
                    if (!destinationSelected || userRequested) binding.mapView.controller.animateTo(userPoint)
                    updateLiveUserPosition(userPoint, it.accuracy)
                }
            }
        }
    }

    /**
     * Continuously tracks user location on the map at all times (decoupled from trip status).
     */
    private fun startContinuousLiveLocationTracking() {
        if (!mapResumed || continuousLocationCallback != null || TripStore(this@MainActivity).target() != null ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 6000L)
            .setMinUpdateIntervalMillis(1500L)
            .setMinUpdateDistanceMeters(2f)
            .build()

        continuousLocationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                if (!mapResumed || continuousLocationCallback !== this) return
                val loc = locationResult.lastLocation ?: return
                val point = GeoPoint(loc.latitude, loc.longitude)
                updateLiveUserPosition(point, loc.accuracy)
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                continuousLocationCallback as LocationCallback,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    private fun updateLiveUserPosition(targetPoint: GeoPoint, accuracy: Float) {
        if (!mapResumed || isFinishing || isDestroyed || !binding.mapView.isAttachedToWindow) return
        halo.meters = accuracy
        halo.center = userMarker?.position ?: targetPoint
        binding.mapView.postInvalidateOnAnimation()
        if (userMarker == null) {
            userMarker = Marker(binding.mapView).apply {
                position = targetPoint
                title = "Your Live Location"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_user_location_dot)
            }
            binding.mapView.overlays.add(userMarker)
            binding.mapView.invalidate()
            return
        }

        // Smooth position transition animation (no flicker/jump)
        val startPoint = userMarker?.position ?: targetPoint
        val startLat = startPoint.latitude
        val startLon = startPoint.longitude
        val targetLat = targetPoint.latitude
        val targetLon = targetPoint.longitude

        val distanceMoved = DistanceUtils.calculateDistanceMeters(startLat, startLon, targetLat, targetLon)
        if (distanceMoved < 0.5) {
            return
        }

        positionAnimator?.cancel()
        positionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 500L
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction.toDouble()
                val currentLat = startLat + (targetLat - startLat) * fraction
                val currentLon = startLon + (targetLon - startLon) * fraction
                val currentPoint = GeoPoint(currentLat, currentLon)

                userMarker?.position = currentPoint
                halo.center = currentPoint
                binding.mapView.invalidate()
            }
            start()
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        currentFocus?.let { imm?.hideSoftInputFromWindow(it.windowToken, 0) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("destination_selected", destinationSelected)
        outState.putString("destination_name", destinationName)
        outState.putDouble("destination_lat", destinationPoint.latitude)
        outState.putDouble("destination_lon", destinationPoint.longitude)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        positionAnimator?.cancel()
        continuousLocationCallback?.let {
            fusedLocationClient.removeLocationUpdates(it)
        }
        searchRunnable?.let { searchHandler.removeCallbacks(it) }
        searchVersion++
        addressTask?.let { searchHandler.removeCallbacks(it) }
        addressWorker.shutdownNow()
        placeWorker.shutdownNow()
        backgroundExecutor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
        // osmdroid detaches automatically when the view leaves the window.
        super.onDestroy()
    }
}

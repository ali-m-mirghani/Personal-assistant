package com.personal.assistant.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.personal.assistant.R
import com.personal.assistant.features.AndroidPlaces
import com.personal.assistant.features.Places

@Composable
fun PlaceRequests(vm: ChatViewModel) {
    val context = LocalContext.current
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        AndroidPlaces.schedule(context.applicationContext)
    }
    val fine = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true && Build.VERSION.SDK_INT >= 29) background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }
    LaunchedEffect(vm.placeRequest) {
        val command = vm.placeRequest ?: return@LaunchedEffect
        vm.placeRequest = null
        val app = context.applicationContext
        val places = Places(app.filesDir)
        fun reply(id: Int, arg: String = "") = vm.placeReply(context.getString(id, arg))
        when (command) {
            is Places.Command.Save -> {
                if (!AndroidPlaces.allowed(app)) {
                    fine.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    reply(R.string.place_permission)
                } else AndroidPlaces.current(app) { at ->
                    if (at != null && places.savePlace(command.name, at.latitude, at.longitude)) reply(R.string.place_saved, command.name)
                    else reply(R.string.place_failed)
                }
            }
            is Places.Command.Add -> {
                val added = places.add(command.place, command.text)
                if (added == null) reply(R.string.place_unknown, command.place)
                else if (!AndroidPlaces.allowed(app)) {
                    fine.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    reply(R.string.place_permission)
                } else {
                    AndroidPlaces.schedule(app)
                    reply(R.string.place_added, added.place)
                }
            }
            is Places.Command.ListAll -> vm.placeReply(
                places.reminders().joinToString("\n") { "• " + it.place + ": " + it.text }.ifEmpty { context.getString(R.string.place_none) }
            )
            is Places.Command.Delete -> {
                val ids = places.reminders().filter { it.place == command.place }.map { it.id }.toSet()
                AndroidPlaces.cancel(app, ids)
                places.remove(ids)
                reply(if (ids.isEmpty()) R.string.place_none else R.string.place_deleted)
            }
        }
    }
}

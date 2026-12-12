package com.xrayvpn.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xrayvpn.data.ProfileStore
import com.xrayvpn.data.StoreFile
import com.xrayvpn.handler.ShareLink
import com.xrayvpn.model.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProfilesViewModel(application: Application) : AndroidViewModel(application) {
    private val _store = MutableStateFlow(StoreFile())
    val store: StateFlow<StoreFile> = _store.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            _store.value = withContext(Dispatchers.IO) { ProfileStore.load(getApplication()) }
        }
    }

    fun addFromLink(link: String): Boolean {
        val profile = ShareLink.parse(link) ?: return false
        val added = ProfileStore.add(getApplication(), profile)
        if (added) {
            ProfileStore.select(getApplication(), profile.id)
            reload()
        }
        return added
    }

    fun remove(id: String) {
        ProfileStore.remove(getApplication(), id)
        reload()
    }

    fun select(id: String) {
        ProfileStore.select(getApplication(), id)
        reload()
    }

    fun selectedProfile(): Profile? = ProfileStore.selectedProfile(getApplication())
}

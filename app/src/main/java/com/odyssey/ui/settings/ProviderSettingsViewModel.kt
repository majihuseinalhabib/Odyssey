package com.odyssey.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.odyssey.data.repository.ProviderRepository
import com.odyssey.data.repository.ProviderTestResult
import com.odyssey.domain.model.ProviderCatalog
import com.odyssey.domain.model.ProviderInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProviderUi(
    val info: ProviderInfo,
    val hasKey: Boolean,
    val model: String,
    val testing: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

@HiltViewModel
class ProviderSettingsViewModel @Inject constructor(
    private val repo: ProviderRepository
) : ViewModel() {

    private val _items = MutableStateFlow(
        ProviderCatalog.cloud.map { ProviderUi(it, repo.hasKey(it.id), repo.model(it.id)) }
    )
    val items: StateFlow<List<ProviderUi>> = _items.asStateFlow()

    private fun update(id: String, change: (ProviderUi) -> ProviderUi) {
        _items.update { list -> list.map { if (it.info.id == id) change(it) else it } }
    }

    /** Kunci kosong berarti kunci lama dipertahankan; hanya nama model yang disimpan. */
    fun save(id: String, key: String, model: String) {
        if (key.isNotBlank()) repo.saveKey(id, key)
        repo.setModel(id, model)
        update(id) {
            it.copy(hasKey = repo.hasKey(id), model = repo.model(id), message = "Tersimpan.", isError = false)
        }
    }

    fun remove(id: String) {
        repo.deleteKey(id)
        update(id) { it.copy(hasKey = false, message = "Kunci dihapus dari HP ini.", isError = false) }
    }

    fun test(id: String) {
        viewModelScope.launch {
            update(id) { it.copy(testing = true, message = null) }
            val result = repo.test(id)
            update(id) {
                when (result) {
                    ProviderTestResult.Ok ->
                        it.copy(testing = false, message = "Koneksi berhasil.", isError = false)
                    is ProviderTestResult.Gagal ->
                        it.copy(testing = false, message = result.pesan, isError = true)
                }
            }
        }
    }
}

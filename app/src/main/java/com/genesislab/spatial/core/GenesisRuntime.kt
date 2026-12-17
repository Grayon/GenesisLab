package com.genesislab.spatial.core

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import androidx.compose.runtime.*
import com.genesislab.spatial.core.alchemy.GameStore
import com.genesislab.spatial.core.alchemy.GenesisAppSession
import com.genesislab.spatial.core.alchemy.HintEngine
import com.genesislab.spatial.core.alchemy.RecipeCatalog
import com.genesislab.spatial.core.model.GameSnapshot
import com.genesislab.spatial.core.persistence.FileSaveRepository
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object GenesisRuntime {
    lateinit var store: GameStore
        private set
    lateinit var hints: HintEngine
        private set
    lateinit var demo: DemoDirector
        private set
    val ui = UiBridgeState()

    @MainThread
    fun initialize(app: Application) {
        if (::store.isInitialized) return
        store = GenesisAppSession.getOrCreate {
            // RecipeCatalog validates the schema, recipe graph and milestones in its constructor.
            val catalog = RecipeCatalog.fromStream(app.assets.open(RecipeCatalog.ASSET_PATH))
            GameStore(catalog, FileSaveRepository(File(app.filesDir, "genesis_save.json")))
        }
        hints = HintEngine(store.catalog)
        demo = DemoDirector(store)
    }
}

/** Process-scoped values only. No window, navigator, Entity or callback lives here. */
class UiBridgeState {
    var muted by mutableStateOf(false)
    var selectedOrbInstanceId by mutableStateOf<String?>(null)
    var deskScale by mutableFloatStateOf(1f)
    var deskOffsetY by mutableFloatStateOf(0f)
    var deskOffsetZ by mutableFloatStateOf(0f)
    var hintRevealLevel by mutableIntStateOf(0)
    var interaction by mutableStateOf<String?>(null)
    var targetBright by mutableStateOf(true)
    val graphOpenedOnce = AtomicBoolean()
    val windowsOpenedOnce = AtomicBoolean()
    var graphMounted = false
    var restorePending = false

    fun resetDesk() {
        deskScale = 1f
        deskOffsetY = 0f
        deskOffsetZ = 0f
    }
}

private val main = Handler(Looper.getMainLooper())

/** Close the read/subscribe gap, and ignore notifications already queued when disposed. */
@MainThread
internal fun GameStore.observeOnMain(accept: (GameSnapshot) -> Unit): () -> Unit {
    var active = true
    var delivered: GameSnapshot? = null
    fun deliver(state: GameSnapshot) {
        if (active && state !== delivered) {
            delivered = state
            accept(state)
        }
    }
    val listener: (GameSnapshot) -> Unit = { state ->
        if (Looper.myLooper() == Looper.getMainLooper()) deliver(state)
        else main.post { deliver(snapshot) }
    }
    addListener(listener)
    deliver(snapshot)
    return {
        active = false
        removeListener(listener)
    }
}

@Composable
fun rememberGameSnapshot(store: GameStore): GameSnapshot {
    val current = remember(store) { mutableStateOf(store.snapshot) }
    DisposableEffect(store) {
        val unsubscribe = store.observeOnMain { current.value = it }
        onDispose { unsubscribe() }
    }
    return current.value
}

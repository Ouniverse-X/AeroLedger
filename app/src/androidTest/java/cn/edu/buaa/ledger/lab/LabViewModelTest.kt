package cn.edu.buaa.ledger.lab

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.platform.app.InstrumentationRegistry
import cn.edu.buaa.ledger.LedgerApp
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class LabViewModelTest {
    @Test fun selectingTheAlreadyLoadedDatasetNeverBlanksTheScreen() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LedgerApp
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = withContext(Dispatchers.Main) {
            ViewModelProvider(owner, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[LabViewModel::class.java]
        }
        try {
            withTimeout(20000) { while (!model.state.value.ready) delay(50) }
            withContext(Dispatchers.Main) {
                model.selectDataset(model.state.value.dataset)
                assertTrue(model.state.value.ready)
            }
            val other = if(model.state.value.demo) LAB_PERSONAL else LAB_DEMO
            withContext(Dispatchers.Main) { model.selectDataset(other) }
            withTimeout(20000) { while (!model.state.value.ready || model.state.value.dataset != other) delay(50) }
            withContext(Dispatchers.Main) { model.selectDataset(other); assertTrue(model.state.value.ready) }
        } finally { withContext(Dispatchers.Main) { owner.viewModelStore.clear() } }
    }
}

package dev.vinyl

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

// Optional contract smoke test. Never read a user's library or credentials.
class ProviderLiveTest {
    @Test fun publicExamples(){
        assumeTrue(System.getenv("VINYL_PROVIDER_TESTS")=="1")
        val song=Track("example","Yellow","Coldplay","Parachutes","","","","",269,"",0,0,0,0,0,2000,"",0)
        val results=Provider.entries.filterNot{it in listOf(Provider.MX,Provider.PAX_MX)}.map{provider->
            val sample=if(provider==Provider.UNISON)song.copy(title="Explorer",artist="Justice",album="Hyperdrama",seconds=249) else song
            val result=runCatching{fetchLyrics(provider,sample)}
            val rows=result.getOrNull()?.rows.orEmpty()
            println("Contract ${provider.title} rows=${rows.size} timedWords=${rows.sumOf{it.words.size}} ${result.exceptionOrNull()?.javaClass?.simpleName.orEmpty()}")
            for(row in rows)assertTrue(row.words.all{it.from>=0&&it.from<it.to&&it.to<=row.line.length})
            rows.isNotEmpty()
        }
        assertTrue(results.any{it})
    }
}

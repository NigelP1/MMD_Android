package uk.makemydaylondon.mmd.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import uk.makemydaylondon.mmd.data.model.NewsItem

class NewsAutoShowTest {

    private val news = NewsItem("https://www.makemydaylondon.uk/news/", updatedAt = "2026-12-05T09:00:00+00:00")

    @Test
    fun showsEachVersionOnce() {
        assertThat(shouldShowNews(news, welcomeShowing = false, lastSeen = "")).isTrue()
        assertThat(shouldShowNews(news, welcomeShowing = false, lastSeen = news.updatedAt)).isFalse()
        assertThat(shouldShowNews(news, welcomeShowing = false, lastSeen = "2026-11-01T09:00:00+00:00")).isTrue()
    }

    @Test
    fun notOverTheWelcomeTipsOrWithoutNews() {
        assertThat(shouldShowNews(news, welcomeShowing = true, lastSeen = "")).isFalse()
        assertThat(shouldShowNews(null, welcomeShowing = false, lastSeen = "")).isFalse()
        assertThat(shouldShowNews(news.copy(updatedAt = ""), welcomeShowing = false, lastSeen = "")).isFalse()
    }
}

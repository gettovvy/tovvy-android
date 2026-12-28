package app.tovvy

import android.app.Application
import app.tovvy.data.Auth
import app.tovvy.push.Push
import app.tovvy.work.Workers

class TovvyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Auth.init(this)
        Push.createChannel(this)
        app.tovvy.places.Places.createChannel(this)
        Workers.schedulePeriodic(this)
        Workers.uploadSoon(this)
    }
}

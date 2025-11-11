package com.example.trailquest.ui.profile


import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.trailquest.R
import com.example.trailquest.data.Dao


class ProfileActivity: AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)
        val dao = Dao(this)
        // Demo uses first user
        val user = dao.login("demo@demo.com","demo1234")
        findViewById<TextView>(R.id.tvUser).text = user?.displayName ?: "Guest"
        val completed = dao.countVisits( dao.listChallenges().firstOrNull()?.id ?: -1 )
        findViewById<TextView>(R.id.tvCompleted).text = "Visits recorded: $completed"
        findViewById<Button>(R.id.btnLogout).setOnClickListener { finish() }
    }
}
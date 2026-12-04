package com.example.bac1

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Calendar
import java.util.TimeZone

class LeaderboardActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_leaderboard)

        val isPrep3 = Grade.isPrep3(this)

        val cairoTz = TimeZone.getTimeZone("Africa/Cairo")
        val cal = Calendar.getInstance(cairoTz)
        val daysLeft = LeaderboardManager.daysLeftUntilFriday(cal.time)
        val leftText = if (daysLeft == 0) "ينتهي اليوم الجمعة" else "باقي $daysLeft يوم على الجمعة"

        findViewById<TextView>(R.id.deadlineText).text =
            "مسابقة أسبوعية (السبت – الجمعة) · الإعلان عن بطل الأسبوع يوم الجمعة · $leftText"

        val recyclerView = findViewById<RecyclerView>(R.id.leaderboardRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)

        LeaderboardManager.getTopStudents(isPrep3) { students ->
            recyclerView.adapter = LeaderboardAdapter(students)
        }
    }
}

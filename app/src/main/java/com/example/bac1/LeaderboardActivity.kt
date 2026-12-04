package com.example.bac1

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Calendar

class LeaderboardActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_leaderboard)

        val isPrep3 = Grade.isPrep3(this)

        val months = listOf(
            "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
            "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
        )
        val cal = Calendar.getInstance()
        val monthName = months[cal.get(Calendar.MONTH)]
        val year = cal.get(Calendar.YEAR)
        val lastDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val daysLeft = lastDay - cal.get(Calendar.DAY_OF_MONTH)
        val leftText = if (daysLeft == 0) "ينتهي اليوم" else "باقي $daysLeft يوم"

        val prizeNote = if (isPrep3) " · تنافس شهري (بدون جائزة)" else ""
        findViewById<TextView>(R.id.deadlineText).text =
            "مسابقة $monthName$year · الإعلان عن البطل يوم $lastDay$monthName · $leftText$prizeNote"

        val recyclerView = findViewById<RecyclerView>(R.id.leaderboardRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)

        LeaderboardManager.getTopStudents(isPrep3) { students ->
            recyclerView.adapter = LeaderboardAdapter(students)
        }
    }
}

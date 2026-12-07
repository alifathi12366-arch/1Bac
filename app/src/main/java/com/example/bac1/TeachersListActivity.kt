package com.example.bac1

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.firestore.FirebaseFirestore

class TeachersListActivity : AppCompatActivity() {

    private lateinit var teachersRecyclerView: RecyclerView
    private lateinit var myTeacherContentButton: Button
    private lateinit var joinTeacherEntryButton: Button

    private val teachersList = mutableListOf<TeacherModel>()
    private lateinit var adapter: TeacherAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_teachers_list)

        teachersRecyclerView = findViewById(R.id.teachersRecyclerView)
        myTeacherContentButton = findViewById(R.id.myTeacherContentButton)
        joinTeacherEntryButton = findViewById(R.id.joinTeacherEntryButton)

        myTeacherContentButton.text = "منصاتي"
        joinTeacherEntryButton.text = "اكتب كود منصتك هنا"

        teachersRecyclerView.layoutManager = LinearLayoutManager(this)
        adapter = TeacherAdapter(teachersList)
        teachersRecyclerView.adapter = adapter

        myTeacherContentButton.setOnClickListener {
            startActivity(Intent(this, MyTeachersActivity::class.java))
        }

        joinTeacherEntryButton.setOnClickListener {
            startActivity(Intent(this, JoinTeacherActivity::class.java))
        }

        fetchTeachersFromFirestore()
    }

    private fun fetchTeachersFromFirestore() {
        val db = FirebaseFirestore.getInstance()
        val mine = (getSharedPreferences("bac1_prefs", MODE_PRIVATE).getString("student_grade", "") ?: "")
            .ifEmpty { TeacherPlatforms.FIRST }

        db.collection("teachers")
            .get()
            .addOnSuccessListener { documents ->
                teachersList.clear()
                for (doc in documents) {
                    val g = (doc.getString("grade") ?: "").ifEmpty { TeacherPlatforms.FIRST }
                    if (g != mine) continue
                    teachersList.add(doc.toObject(TeacherModel::class.java))
                }
                adapter.notifyDataSetChanged()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "خطأ في جلب البيانات: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }
}

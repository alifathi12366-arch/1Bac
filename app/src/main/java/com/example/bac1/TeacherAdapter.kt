package com.example.bac1

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.RatingBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView

data class TeacherModel(
    val id: String = "",
    val name: String = "",
    val subject: String = "",
    val phone: String = "",
    val studentsCount: Int = 0,
    val rating: Double = 0.0,
    val ratingCount: Int = 0
)

class TeacherAdapter(private val teachersList: List<TeacherModel>) :
    RecyclerView.Adapter<TeacherAdapter.TeacherViewHolder>() {

    class TeacherViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvName: TextView = itemView.findViewById(R.id.teacherItemName)
        val tvSubject: TextView = itemView.findViewById(R.id.teacherItemSubject)
        val tvStudentsCount: TextView = itemView.findViewById(R.id.teacherItemStudentsCount)
        val tvPhone: TextView = itemView.findViewById(R.id.teacherItemPhone)
        val btnWhatsapp: Button = itemView.findViewById(R.id.btnWhatsappContact)
        val ratingBarDisplay: RatingBar = itemView.findViewById(R.id.teacherItemRatingBar)
        val tvRatingCount: TextView = itemView.findViewById(R.id.teacherItemRatingCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TeacherViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_teacher, parent, false)
        return TeacherViewHolder(view)
    }

    override fun onBindViewHolder(holder: TeacherViewHolder, position: Int) {
        val teacher = teachersList[position]

        val darkTitle = Color.parseColor("#111827")
        val darkSub = Color.parseColor("#4B5563")
        val tealAccent = Color.parseColor("#0F766E")

        holder.tvName.text = teacher.name
        holder.tvName.setTextColor(darkTitle)

        holder.tvSubject.text = "المادة: ${teacher.subject}"
        holder.tvSubject.setTextColor(darkSub)

        holder.tvStudentsCount.text = "👥 ${teacher.studentsCount} طالب مسجل"
        holder.tvStudentsCount.setTextColor(tealAccent)

        holder.tvPhone.text = "📞 ${teacher.phone}"
        holder.tvPhone.setTextColor(darkTitle)

        holder.ratingBarDisplay.rating = teacher.rating.toFloat()
        holder.tvRatingCount.text = if (teacher.ratingCount > 0)
            "(${String.format("%.1f", teacher.rating)} من ${teacher.ratingCount} تقييم)"
        else
            "(لسه مفيش تقييمات)"
        holder.tvRatingCount.setTextColor(darkSub)

        holder.btnWhatsapp.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#25D366"))
        holder.btnWhatsapp.setTextColor(Color.WHITE)

        holder.btnWhatsapp.setOnClickListener {
            val context = holder.itemView.context
            val phoneNumber = teacher.phone.trim()

            if (phoneNumber.isNotEmpty()) {
                val message = "السلام عليكم يا أستاذ ${teacher.name}، أنا طالب في تطبيق 1Bac وعاوز أشترك مع حضرتك."
                val url = "https://api.whatsapp.com/send?phone=$phoneNumber&text=${Uri.encode(message)}"

                val intent = Intent(Intent.ACTION_VIEW)
                intent.data = Uri.parse(url)
                try {
                    context.startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(context, "تطبيق الواتساب غير مثبت لديك", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(context, "رقم المدرس غير متاح حالياً", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun getItemCount(): Int = teachersList.size
    }
    

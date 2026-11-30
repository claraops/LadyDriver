package com.ladydriver.app.activities.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentAdminDriverReviewsBinding
import com.ladydriver.app.models.Review
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class AdminDriverReviewsFragment : Fragment() {

    private var _binding: FragmentAdminDriverReviewsBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var driverId = ""

    companion object {
        fun newInstance(driverId: String) = AdminDriverReviewsFragment().apply {
            arguments = Bundle().apply { putString("driver_id", driverId) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAdminDriverReviewsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        driverId = arguments?.getString("driver_id") ?: ""
        loadReviews()
    }

    private fun loadReviews() {
        lifecycleScope.launch {
            val reviews = repository.getUserReviews(driverId)
            val driver = repository.getDriverData(driverId)
            val avgRating = driver.getOrNull()?.noteMoyenne ?: 0f

            binding.tvAvgRating.text = String.format("%.1f", avgRating)
            binding.tvReviewsCount.text = "${reviews.size} avis"
            binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
            binding.recyclerView.adapter = ReviewAdapter(reviews)
        }
    }

    inner class ReviewAdapter(private val reviews: List<Review>) : RecyclerView.Adapter<ReviewAdapter.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_admin_driver_review, parent, false))
        }
        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(reviews[position])
        override fun getItemCount() = reviews.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            private val tvStars: TextView = v.findViewById(R.id.tvStars)
            private val tvDate: TextView = v.findViewById(R.id.tvDate)
            private val tvTags: TextView = v.findViewById(R.id.tvTags)
            private val tvComment: TextView = v.findViewById(R.id.tvComment)

            fun bind(review: Review) {
                tvStars.text = "\u2605".repeat(review.note)
                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                tvDate.text = sdf.format(review.dateCreation.toDate())
                if (review.tags.isNotBlank()) {
                    tvTags.text = review.tags
                    tvTags.visibility = View.VISIBLE
                } else {
                    tvTags.visibility = View.GONE
                }
                tvComment.text = review.commentaire
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

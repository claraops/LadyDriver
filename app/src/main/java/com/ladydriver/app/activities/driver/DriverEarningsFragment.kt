package com.ladydriver.app.activities.driver

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.databinding.FragmentDriverEarningsBinding
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class DriverEarningsFragment : Fragment() {

    private var _binding: FragmentDriverEarningsBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDriverEarningsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        loadEarnings()
    }

    private fun loadEarnings() {
        lifecycleScope.launch {
            val currentUser = repository.getCurrentUser() ?: return@launch
            val driver = repository.getDriverData(currentUser.uid)
            if (driver.isSuccess) {
                val d = driver.getOrNull()!!
                binding.tvBalance.text = String.format("%.2f €", d.argentDisponible)
                binding.tvTotalEarned.text = String.format("%.2f €", d.argentGagne)
                binding.tvTotalRides.text = "${d.nombreCourses} courses"
                binding.tvWeeklyRides.text = "${d.nombreCourses} total"
            } else {
                Toast.makeText(requireContext(), "Impossible de charger les gains", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

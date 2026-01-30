package com.example.movefm.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.movefm.R
import com.example.movefm.SpotifyAdapter
import com.example.movefm.SpotifyTrack
import com.example.movefm.databinding.FragmentHomeBinding

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        val root: View = binding.root

        // Set Welcome Text
        val name = requireActivity().intent.getStringExtra("name")
        if (name != null) {
             binding.welcomeText.text = "Welcome, $name"
        }

        // Initialize RecyclerView
        binding.rvTopListened.layoutManager = LinearLayoutManager(context)

        // Initial Mock Data (Static Placeholders)
        val initialMockTracks = listOf(
            SpotifyTrack("Song 1", "Artist 1", R.drawable.placeholder),
            SpotifyTrack("Song 2", "Artist 2", R.drawable.placeholder),
            SpotifyTrack("Song 3", "Artist 3", R.drawable.placeholder),
            SpotifyTrack("Song 4", "Artist 4", R.drawable.placeholder),
            SpotifyTrack("Song 5", "Artist 5", R.drawable.placeholder)
        )
        binding.rvTopListened.adapter = SpotifyAdapter(initialMockTracks)

        // Initialize Recommendations RecyclerView
        binding.rvRecommendations.layoutManager = LinearLayoutManager(context)

        val recommendationMockTracks = listOf(
            SpotifyTrack("Drivers License", "Olivia Rodrigo", R.drawable.placeholder),
            SpotifyTrack("Montero", "Lil Nas X", R.drawable.placeholder),
            SpotifyTrack("Stay", "The Kid LAROI", R.drawable.placeholder),
            SpotifyTrack("Good 4 U", "Olivia Rodrigo", R.drawable.placeholder),
            SpotifyTrack("Levitating", "Dua Lipa", R.drawable.placeholder)
        )
        binding.rvRecommendations.adapter = SpotifyAdapter(recommendationMockTracks)

        // Random Genre Logic
        val genres = listOf("Pop", "Rock", "Hip Hop", "Jazz", "Classical", "R&B", "Electronic", "Country", "Indie", "Metal")
        val randomGenre = genres.random()
        binding.tvGenreContent.text = getString(R.string.todays_genre) + " " + randomGenre

        // User Points Logic
        val randomPoints = (100..1000).random()
        val userName = requireActivity().intent.getStringExtra("name") ?: "User"
        binding.tvPointsContent.text = getString(R.string.user_points, userName, randomPoints)

        // Handle Connect Spotify Button
        binding.btnConnectSpotify.setOnClickListener {
            // In a real app, this would trigger the actual API call
            Toast.makeText(context, "Connected to Spotify (Mock)", Toast.LENGTH_SHORT).show()
        }

        return root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
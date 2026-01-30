package com.example.movefm.ui.history

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.movefm.R
import com.example.movefm.SpotifyAdapter
import com.example.movefm.SpotifyTrack
import com.example.movefm.databinding.FragmentRecentlyListenedBinding

class RecentlyListenedFragment : Fragment() {

    private var _binding: FragmentRecentlyListenedBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRecentlyListenedBinding.inflate(inflater, container, false)
        val root: View = binding.root

        // Mock Data: 10 recently listened tracks
        val mockTracks = listOf(
            SpotifyTrack("Recent Song 1", "Artist A", R.drawable.placeholder),
            SpotifyTrack("Recent Song 2", "Artist B", R.drawable.placeholder),
            SpotifyTrack("Recent Song 3", "Artist C", R.drawable.placeholder),
            SpotifyTrack("Recent Song 4", "Artist D", R.drawable.placeholder),
            SpotifyTrack("Recent Song 5", "Artist E", R.drawable.placeholder),
            SpotifyTrack("Recent Song 6", "Artist F", R.drawable.placeholder),
            SpotifyTrack("Recent Song 7", "Artist G", R.drawable.placeholder),
            SpotifyTrack("Recent Song 8", "Artist H", R.drawable.placeholder),
            SpotifyTrack("Recent Song 9", "Artist I", R.drawable.placeholder),
            SpotifyTrack("Recent Song 10", "Artist J", R.drawable.placeholder)
        )

        binding.rvRecentlyListened.layoutManager = LinearLayoutManager(context)
        binding.rvRecentlyListened.adapter = SpotifyAdapter(mockTracks)

        return root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

package com.example.movefm

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class SpotifyAdapter(private val tracks: List<SpotifyTrack>) :
    RecyclerView.Adapter<SpotifyAdapter.TrackViewHolder>() {

    class TrackViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivAlbumArt: ImageView = view.findViewById(R.id.iv_album_art)
        val tvSongName: TextView = view.findViewById(R.id.tv_song_name)
        val tvArtistName: TextView = view.findViewById(R.id.tv_artist_name)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TrackViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_spotify_song, parent, false)
        return TrackViewHolder(view)
    }

    override fun onBindViewHolder(holder: TrackViewHolder, position: Int) {
        val track = tracks[position]
        holder.tvSongName.text = track.name
        holder.tvArtistName.text = track.artist
        
        // Load image using Glide (even though we use resource ID for now, Glide is good practice)
        // Or since it's a resource ID, we can just set it directly, but let's use Glide as requested/planned
        Glide.with(holder.itemView.context)
            .load(track.imageResId)
            .placeholder(R.drawable.placeholder)
            .error(R.drawable.placeholder)
            .into(holder.ivAlbumArt)
    }

    override fun getItemCount() = tracks.size
}

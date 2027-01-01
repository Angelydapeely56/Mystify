package com.mystify.android.data

import com.mystify.android.domain.model.*
import com.mystify.android.domain.repository.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl

private fun Obj.image() = list("images").firstOrNull()?.s("url")
private fun Obj.id() = s("id").orEmpty()
private fun Obj.name() = s("name").orEmpty()
private fun Obj.uri() = s("uri").orEmpty()
private fun Obj.artist() = ArtistSummary(id(),name(),uri(),image())
private fun Obj.artists() = list("artists").map { it.artist() }
private fun Obj.album() = AlbumSummary(id(),name(),uri(),artists(),image(),s("release_date"),
    s("album_type") ?: "album",n("total_tracks").toInt())
internal fun Obj.track(album:Obj=o("album")) = Track(id(),name(),uri(),artists(),album.name(),album.s("id"),
    album.image(),n("duration_ms"),s("explicit").toBoolean(),s("is_local").toBoolean(),previewUrl=s("preview_url"))
private fun Obj.playlist() = PlaylistSummary(id(),name(),s("description").orEmpty(),o("owner").s("display_name").orEmpty(),
    o("owner").s("id"),image(),(o("items").n("total")+if("items" in this) 0 else o("tracks").n("total")).toInt(),
    s("public").toBoolean(),s("collaborative").toBoolean())

internal fun playlistChanges(name:String,description:String):Obj {
    require(name.isNotBlank())
    return buildJsonObject {
        put("name",name.trim())
        put("description",description)
    }
}

internal class Catalog(private val api:Api):CatalogRepository,LibraryRepository {
    override suspend fun currentUser() = result { api.get("me").profile() }
    override suspend fun homeShelves() = result {
        val recent=api.get("me/player/recently-played").list().mapNotNull { it["track"] as? Obj }
            .distinctBy { it.id() }.map { ShelfItem.TrackItem(it.track()) }
        val lists=api.get("me/playlists").list().map { ShelfItem.PlaylistItem(it.playlist()) }
        val albums=api.get("me/albums").list().map { ShelfItem.AlbumItem(it.o("album").album()) }
        listOf(HomeShelf("recent","Recently played",items=recent),HomeShelf("lists","Your playlists",items=lists),
            HomeShelf("albums","Saved albums",items=albums)).filter { it.items.isNotEmpty() }
    }
    override suspend fun newReleases() = result {
        api.get("search","q" to "tag:new","type" to "album").o("albums").list().map { it.album() }
    }
    override suspend fun search(query:String,limit:Int) = result {
        val obj=api.get("search","q" to query,"type" to "track,artist,album,playlist","limit" to limit.coerceIn(1,10))
        SearchResults(query,obj.o("tracks").list().map { it.track() },obj.o("artists").list().map { it.artist() },
            obj.o("albums").list().map { it.album() },obj.o("playlists").list().map { it.playlist() })
    }
    private suspend fun pages(path:String,first:Obj):List<Obj> {
        val items=first.list().toMutableList()
        var page=first
        var offset=first.n("offset")
        while(page.s("next")!=null && page.n("limit")>0) {
            offset+=page.n("limit")
            page=api.get(path,"offset" to offset,"limit" to 50)
            items.addAll(page.list())
        }
        return items
    }
    override suspend fun album(id:String) = result {
        val a=api.get("albums/$id")
        AlbumDetail(a.album(),a.s("label"),pages("albums/$id/tracks",a.o("tracks")).map { it.track(a) },
            contains(listOf("spotify:album:$id")).firstOrNull()==true)
    }
    override suspend fun artist(id:String) = result {
        val a=api.get("artists/$id")
        val albums=api.get("artists/$id/albums").list().map { it.album() }
        ArtistDetail(id,a.name(),a.uri(),a.image(),a.o("followers").n("total"),
            albums=albums,isFollowing=contains(listOf("spotify:artist:$id")).firstOrNull()==true)
    }
    private suspend fun save(uri:String,enabled:Boolean) = result {
        api.call("me/library",if(enabled) "PUT" else "DELETE",null,"uris" to uri)
        Unit
    }
    private suspend fun contains(uris:List<String>) = api.call("me/library/contains","GET",null,
        "uris" to uris.joinToString(",")).jsonArray.map { it.jsonPrimitive.boolean }
    override suspend fun followArtist(id:String,follow:Boolean)=save("spotify:artist:$id",follow)
    override suspend fun saveAlbum(id:String,save:Boolean)=this.save("spotify:album:$id",save)
    override suspend fun setTrackLiked(trackId:String,liked:Boolean)=save("spotify:track:$trackId",liked)
    override suspend fun areTracksLiked(trackIds:List<String>) = result {
        trackIds.chunked(40).flatMap { ids -> ids.zip(contains(ids.map { "spotify:track:$it" })) }.toMap()
    }
    private suspend fun library(type:String,limit:Int,offset:Int) =
        api.get("me/$type","limit" to limit.coerceIn(1,50),"offset" to offset).list()
    override suspend fun playlists(limit:Int,offset:Int) = result { library("playlists",limit,offset).map { it.playlist() } }
    override suspend fun likedTracks(limit:Int,offset:Int) = result {
        library("tracks",limit,offset).mapNotNull { (it["track"] as? Obj)?.track()?.copy(isLiked=true) }
    }
    override suspend fun savedAlbums(limit:Int,offset:Int) = result {
        library("albums",limit,offset).map { it.o("album").album() }
    }
    override suspend fun followedArtists(limit:Int) = result {
        api.get("me/following","type" to "artist","limit" to limit.coerceIn(1,50)).o("artists").list().map { it.artist() }
    }
    override suspend fun playlist(id:String) = result {
        val p=api.get("playlists/$id")
        val page=p["items"] as? Obj ?: p["tracks"] as? Obj ?: throw Failure(AppError.Forbidden())
        PlaylistDetail(p.playlist(),pages("playlists/$id/items",page).mapNotNull {
            ((it["item"] as? Obj) ?: (it["track"] as? Obj))?.track()
        },p.s("snapshot_id"))
    }
    override suspend fun updatePlaylistDetails(playlistId:String,name:String,description:String) = result {
        require(playlistId.matches(Regex("[A-Za-z0-9]+")))
        api.call("playlists/$playlistId","PUT",playlistChanges(name,description))
        Unit
    }
    override suspend fun createPlaylist(name:String,description:String,isPublic:Boolean) = result {
        api.call("me/playlists","POST",buildJsonObject {
            put("name",name)
            put("description",description)
            put("public",isPublic)
        }).jsonObject.playlist()
    }
    override suspend fun addTracksToPlaylist(playlistId:String,trackUris:List<String>) = result {
        trackUris.chunked(100).forEach { batch ->
            api.call("playlists/$playlistId/items","POST",buildJsonObject { put("uris",strings(batch)) })
        }
    }
    override suspend fun removeTracksFromPlaylist(playlistId:String,trackUris:List<String>) = result {
        trackUris.chunked(100).forEach { batch ->
            api.call("playlists/$playlistId/items","DELETE",buildJsonObject {
                put("items",JsonArray(batch.map { buildJsonObject { put("uri",it) } }))
            })
        }
    }
}

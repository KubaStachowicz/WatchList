package com.example.watchlist

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

data class WatchlistMovie(
    val id: Int,
    val title: String,
    val overview: String,
    val posterPath: String?,
    val voteAverage: Double
)

class WatchlistDatabaseHelper(context: Context) : SQLiteOpenHelper(context, "watchlist.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE watchlist_table (id INTEGER PRIMARY KEY, title TEXT, overview TEXT, posterPath TEXT, voteAverage REAL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS watchlist_table")
        onCreate(db)
    }

    fun getAllMovies(): List<WatchlistMovie> {
        val list = mutableListOf<WatchlistMovie>()
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT * FROM watchlist_table", null)
        if (cursor.moveToFirst()) {
            do {
                list.add(
                    WatchlistMovie(
                        id = cursor.getInt(0),
                        title = cursor.getString(1),
                        overview = cursor.getString(2),
                        posterPath = cursor.getString(3),
                        voteAverage = cursor.getDouble(4)
                    )
                )
            } while (cursor.moveToNext())
        }
        cursor.close()
        return list
    }

    fun insertMovie(movie: WatchlistMovie) {
        val db = this.writableDatabase
        val values = ContentValues().apply {
            put("id", movie.id)
            put("title", movie.title)
            put("overview", movie.overview)
            put("posterPath", movie.posterPath)
            put("voteAverage", movie.voteAverage)
        }
        db.insertWithOnConflict("watchlist_table", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteMovie(id: Int) {
        val db = this.writableDatabase
        db.delete("watchlist_table", "id = ?", arrayOf(id.toString()))
    }
}

data class DetailedMovie(
    val title: String,
    val overview: String,
    val posterPath: String?,
    val voteAverage: Double
)

class MainActivity : ComponentActivity() {
    private val apiKey = "593b0d0334557cffb892521965a94443"
    private val retrofit = Retrofit.Builder()
        .baseUrl("https://api.themoviedb.org/3/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()
    private val tmdbApi = retrofit.create(TmdbApi::class.java)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dbHelper = WatchlistDatabaseHelper(this)

        setContent {
            var currentScreen by remember { mutableStateOf("main") }
            var selectedMovie by remember { mutableStateOf<DetailedMovie?>(null) }

            if (currentScreen == "main") {
                MainScreen(
                    api = tmdbApi,
                    apiKey = apiKey,
                    dbHelper = dbHelper,
                    onMovieClick = { movie ->
                        selectedMovie = movie
                        currentScreen = "details"
                    }
                )
            } else if (currentScreen == "details" && selectedMovie != null) {
                DetailsScreen(
                    movie = selectedMovie!!,
                    onBackClick = {
                        currentScreen = "main"
                        selectedMovie = null
                    }
                )
            }
        }
    }
}

@Composable
fun MainScreen(api: TmdbApi, apiKey: String, dbHelper: WatchlistDatabaseHelper, onMovieClick: (DetailedMovie) -> Unit) {
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf(listOf<Movie>()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var savedMovies by remember { mutableStateOf(listOf<WatchlistMovie>()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(selectedTab) {
        if (selectedTab == 1) {
            withContext(Dispatchers.IO) {
                savedMovies = dbHelper.getAllMovies()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Moja WatchLista",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(16.dp)
        )

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }) {
                Text("Wyszukiwarka", modifier = Modifier.padding(16.dp))
            }
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }) {
                Text("Zapisane", modifier = Modifier.padding(16.dp))
            }
        }

        if (selectedTab == 0) {
            Column(modifier = Modifier.padding(16.dp)) {
                TextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Wyszukaj film...") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        if (searchQuery.isNotEmpty()) {
                            scope.launch {
                                isLoading = true
                                errorMessage = null
                                try {
                                    val response = api.searchMovies(apiKey, searchQuery)
                                    searchResults = response.results
                                    if (searchResults.isEmpty()) {
                                        errorMessage = "Nie znaleziono filmów."
                                    }
                                } catch (e: Exception) {
                                    errorMessage = "Błąd połączenia z siecią."
                                } finally {
                                    isLoading = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Szukaj")
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                errorMessage?.let { error ->
                    Text(text = error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp))
                }

                if (!isLoading && errorMessage == null) {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(searchResults) { movie ->
                            MovieRow(
                                title = movie.title,
                                overview = movie.overview,
                                posterPath = movie.posterPath,
                                voteAverage = movie.voteAverage,
                                onClick = {
                                    onMovieClick(DetailedMovie(movie.title, movie.overview, movie.posterPath, movie.voteAverage))
                                },
                                trailingContent = {
                                    Button(
                                        onClick = {
                                            scope.launch(Dispatchers.IO) {
                                                dbHelper.insertMovie(
                                                    WatchlistMovie(
                                                        id = movie.id,
                                                        title = movie.title,
                                                        overview = movie.overview,
                                                        posterPath = movie.posterPath,
                                                        voteAverage = movie.voteAverage
                                                    )
                                                )
                                            }
                                        }
                                    ) {
                                        Text("Zapisz")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        if (selectedTab == 1) {
            if (savedMovies.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Brak zapisanych filmów.")
                }
            } else {
                LazyColumn(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(savedMovies) { dbMovie ->
                        MovieRow(
                            title = dbMovie.title,
                            overview = dbMovie.overview,
                            posterPath = dbMovie.posterPath,
                            voteAverage = dbMovie.voteAverage,
                            onClick = {
                                onMovieClick(DetailedMovie(dbMovie.title, dbMovie.overview, dbMovie.posterPath, dbMovie.voteAverage))
                            },
                            trailingContent = {
                                Button(
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    onClick = {
                                        scope.launch(Dispatchers.IO) {
                                            dbHelper.deleteMovie(dbMovie.id)
                                            savedMovies = dbHelper.getAllMovies()
                                        }
                                    }
                                ) {
                                    Text("Usuń")
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(movie: DetailedMovie, onBackClick: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Szczegóły filmu") },
                navigationIcon = {
                    Button(onClick = onBackClick, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("Powrót")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (movie.posterPath != null) {
                AsyncImage(
                    model = "https://image.tmdb.org/t/p/w342${movie.posterPath}",
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .aspectRatio(0.7f)
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            Text(text = movie.title, style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "Ocena: ${movie.voteAverage}/10", style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = movie.overview, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun MovieRow(
    title: String,
    overview: String,
    posterPath: String?,
    voteAverage: Double,
    onClick: () -> Unit,
    trailingContent: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (posterPath != null) {
                AsyncImage(
                    model = "https://image.tmdb.org/t/p/w92$posterPath",
                    contentDescription = null,
                    modifier = Modifier
                        .width(60.dp)
                        .height(90.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = "Ocena: $voteAverage", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = overview, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
            }
            Spacer(modifier = Modifier.width(8.dp))
            trailingContent()
        }
    }
}
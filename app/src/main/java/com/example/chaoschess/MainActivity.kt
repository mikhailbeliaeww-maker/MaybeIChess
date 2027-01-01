package com.example.chaoschess

import android.content.Context
import android.media.MediaPlayer
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ChaosChessApp() }
    }
}

enum class CaptureType { LASER_EYES, SLICE, EXPLOSION, DEVOUR }

data class CapturingEffect(
    val id: Long, val type: CaptureType,
    val fromSquare: Square, val toSquare: Square,
    val startTime: Long, val duration: Long = 900L
)

data class FlyingCharacter(
    val id: Long, val emoji: String, val message: String,
    val startX: Float, val startY: Float,
    val endX: Float, val endY: Float,
    val startTime: Long, val duration: Long = 3500L
)

data class Particle(
    val id: Long, val x: Float, val y: Float,
    val vx: Float, val vy: Float, val color: Color,
    val startTime: Long, val duration: Long, val size: Float
)

@Composable
fun ChaosChessApp() {
    val context = LocalContext.current
    val engine = remember { ChessEngine() }
    val scope = rememberCoroutineScope()

    var boardVersion by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<Square?>(null) }
    var legalMoves by remember { mutableStateOf<List<Move>>(emptyList()) }

    var whiteTime by remember { mutableStateOf(180_000L) }
    var blackTime by remember { mutableStateOf(180_000L) }
    var gameOver by remember { mutableStateOf(false) }
    var gameOverMessage by remember { mutableStateOf("") }
    var bombPlanted by remember { mutableStateOf(false) }
    var bombExploded by remember { mutableStateOf(false) }

    var effects by remember { mutableStateOf(listOf<CapturingEffect>()) }
    var characters by remember { mutableStateOf(listOf<FlyingCharacter>()) }
    var particles by remember { mutableStateOf(listOf<Particle>()) }

    var spinsAvailable by remember { mutableStateOf(3) }
    var lastDrop by remember { mutableStateOf<String?>(null) }

    val playerColor = Color.WHITE

    // Таймер
    LaunchedEffect(gameOver) {
        while (!gameOver) {
            delay(100)
            val t = engine.turn
            if (t == Color.WHITE) {
                whiteTime = (whiteTime - 100).coerceAtLeast(0)
                if (whiteTime == 0L && !gameOver) {
                    gameOver = true; gameOverMessage = "TERRORIST WIN"
                    if (bombPlanted) bombExploded = true
                    playSound(context, "terrorist_win")
                }
            } else {
                blackTime = (blackTime - 100).coerceAtLeast(0)
                if (blackTime == 0L && !gameOver) {
                    gameOver = true; gameOverMessage = "TERRORIST WIN"
                    if (bombPlanted) bombExploded = true
                    playSound(context, "terrorist_win")
                }
            }
            val left = if (t == Color.WHITE) whiteTime else blackTime
            if (left <= 20_000 && left > 0 && !bombPlanted) {
                bombPlanted = true
                playSound(context, "bomb_planted")
            }
        }
    }

    // Спавн персонажей
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(5000, 11000))
            if (gameOver) continue
            val (emoji, msg) = CHARACTER_SPAWNS.random()
            val fromLeft = Random.nextBoolean()
            val startX = if (fromLeft) -150f else 1300f
            val endX = if (fromLeft) 1300f else -150f
            val y = Random.nextFloat() * 900f + 100f
            characters = characters + FlyingCharacter(
                id = Random.nextLong(), emoji = emoji, message = msg,
                startX = startX, startY = y, endX = endX, endY = y + Random.nextFloat() * 300f - 150f,
                startTime = System.currentTimeMillis()
            )
        }
    }

    // Очистка
    LaunchedEffect(Unit) {
        while (true) {
            delay(100)
            val now = System.currentTimeMillis()
            effects = effects.filter { now - it.startTime < it.duration }
            characters = characters.filter { now - it.startTime < it.duration }
            particles = particles.filter { now - it.startTime < it.duration }
        }
    }

    fun spawnParticles(at: Square) {
        val now = System.currentTimeMillis()
        val list = (1..24).map {
            Particle(
                id = Random.nextLong(),
                x = at.file.toFloat(), y = at.rank.toFloat(),
                vx = (Random.nextFloat() - 0.5f) * 900f,
                vy = -Random.nextFloat() * 600f - 200f,
                color = listOf(Color.Red, Color.Yellow, Color.Cyan, Color.Magenta, Color.White).random(),
                startTime = now, duration = 800L,
                size = Random.nextFloat() * 14f + 6f
            )
        }
        particles = particles + list
    }

    fun selectSquare(sq: Square) {
        if (gameOver) return
        if (engine.turn != playerColor) return
        val p = engine.pieceAt(sq)
        if (p != null && p.color == engine.turn) {
            selected = sq
            legalMoves = engine.getLegalMovesFor(sq)
            return
        }
        val from = selected ?: return
        val move = legalMoves.find { it.to == sq } ?: run {
            selected = null; legalMoves = emptyList(); return
        }
        val captured = engine.pieceAt(move.to)
        engine.applyMove(move)
        boardVersion++
        if (captured != null) {
            effects = effects + CapturingEffect(
                id = Random.nextLong(),
                type = CaptureType.values().random(),
                fromSquare = move.from, toSquare = move.to,
                startTime = System.currentTimeMillis()
            )
            spawnParticles(move.to)
            spinsAvailable++
            playSound(context, "capture")
        }
        checkGameEnd(engine, playerColor)?.let { (over, msg, ctWin) ->
            if (over) {
                gameOver = true
                gameOverMessage = msg
                if (bombPlanted && ctWin) playSound(context, "counter_terrorist_win")
                else if (bombPlanted) playSound(context, "terrorist_win")
            }
        }
        selected = null; legalMoves = emptyList()

        // Ход бота
        if (!gameOver && engine.turn != playerColor) {
            scope.launch {
                delay(500)
                val botMoves = engine.getAllLegalMoves(engine.turn)
                if (botMoves.isEmpty()) return@launch
                val botMove = botMoves.filter { it.capturedPiece != null }.randomOrNull()
                    ?: botMoves.random()
                val botCaptured = engine.pieceAt(botMove.to)
                engine.applyMove(botMove)
                boardVersion++
                if (botCaptured != null) {
                    effects = effects + CapturingEffect(
                        id = Random.nextLong(),
                        type = CaptureType.values().random(),
                        fromSquare = botMove.from, toSquare = botMove.to,
                        startTime = System.currentTimeMillis()
                    )
                    spawnParticles(botMove.to)
                    spinsAvailable++
                }
                checkGameEnd(engine, playerColor)?.let { (over, msg, ctWin) ->
                    if (over) {
                        gameOver = true
                        gameOverMessage = msg
                        if (bombPlanted && ctWin) playSound(context, "counter_terrorist_win")
                        else if (bombPlanted) playSound(context, "terrorist_win")
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0A0E1A))) {
        Column(Modifier.fillMaxSize()) {
            ClockDisplay(
                time = blackTime, isActive = engine.turn == Color.BLACK && !gameOver,
                bombPlanted = bombPlanted && engine.turn == Color.BLACK,
                modifier = Modifier.fillMaxWidth().padding(8.dp)
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                ChessBoardView(engine, boardVersion, selected, legalMoves) { selectSquare(it) }
                EffectsOverlay(effects, particles, characters)
            }
            ClockDisplay(
                time = whiteTime, isActive = engine.turn == Color.WHITE && !gameOver,
                bombPlanted = bombPlanted && engine.turn == Color.WHITE,
                modifier = Modifier.fillMaxWidth().padding(8.dp)
            )
            Row(Modifier.fillMaxWidth().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        if (spinsAvailable > 0) {
                            spinsAvailable--
                            val drop = spinGacha()
                            lastDrop = drop
                            playSound(context, if (drop != null) "skin_drop" else "gacha_fail")
                        }
                    },
                    enabled = spinsAvailable > 0 && !gameOver,
                    modifier = Modifier.weight(1f)
                ) { Text("SPIN (${spinsAvailable})") }
                lastDrop?.let {
                    Text("DROPPED: $it", color = Color.Yellow, fontSize = 12.sp)
                }
            }
        }

        if (bombPlanted && !gameOver) {
            BombOverlay(
                timeLeftMs = if (engine.turn == playerColor) whiteTime else blackTime,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 90.dp)
            )
        }
        if (bombExploded) ExplosionOverlay()

        if (gameOver) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val color = if (gameOverMessage.contains("COUNTER")) Color.Cyan
                    else if (gameOverMessage == "DRAW") Color.Yellow else Color.Red
                    Text(gameOverMessage, color = color, fontSize = 44.sp,
                        fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = {
                        engine.setupInitialPosition()
                        whiteTime = 180_000L; blackTime = 180_000L
                        gameOver = false; gameOverMessage = ""
                        bombPlanted = false; bombExploded = false
                        selected = null; legalMoves = emptyList()
                        boardVersion++
                    }) { Text("REMATCH") }
                }
            }
        }
    }
}

fun checkGameEnd(engine: ChessEngine, playerColor: Color): Triple<Boolean, String, Boolean>? {
    val next = engine.turn
    if (engine.isCheckmate(next)) {
        val ctWin = next != playerColor
        return Triple(true, if (ctWin) "COUNTER-TERRORIST WIN" else "TERRORIST WIN", ctWin)
    }
    if (engine.isStalemate(next)) return Triple(true, "DRAW", true)
    return null
}

@Composable
fun ClockDisplay(time: Long, isActive: Boolean, bombPlanted: Boolean, modifier: Modifier) {
    val s = time / 1000
    val m = s / 60
    val sec = s % 60
    val pulse = if (bombPlanted) {
        val t = rememberInfiniteTransition(label = "bomb")
        val a by t.animateFloat(0.5f, 1f, infiniteRepeatable(tween(400), RepeatMode.Reverse), label = "pulse")
        a
    } else 1f

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            String.format("%02d:%02d", m, sec),
            color = when {
                bombPlanted -> Color.Red.copy(alpha = pulse)
                isActive -> Color.Yellow
                else -> Color.White
            },
            fontSize = 26.sp, fontWeight = FontWeight.Bold
        )
        if (bombPlanted) Text(" BOMB", fontSize = 26.sp)
    }
}

@Composable
fun ChessBoardView(
    engine: ChessEngine, boardVersion: Int,
    selected: Square?, legalMoves: List<Move>,
    onSquareClick: (Square) -> Unit
) {
    val light = Color(0xFFEEDDBB)
    val dark = Color(0xFF6B4423)
    @Suppress("UNUSED_VARIABLE") val v = boardVersion
    Column(Modifier.fillMaxSize()) {
        for (rank in 7 downTo 0) {
            Row(Modifier.fillMaxWidth().weight(1f)) {
                for (file in 0..7) {
                    val sq = Square(file, rank)
                    val piece = engine.pieceAt(sq)
                    val isSel = selected == sq
                    val isLegal = legalMoves.any { it.to == sq }
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .background(if ((file + rank) % 2 == 0) light else dark)
                            .then(if (isSel) Modifier.background(Color.Yellow.copy(alpha = 0.55f)) else Modifier)
                            .clickable { onSquareClick(sq) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLegal) {
                            Box(Modifier.size(18.dp)
                                .background(Color.Green.copy(alpha = 0.55f), CircleShape))
                        }
                        piece?.let {
                            Text(
                                pieceToEmoji(it), fontSize = 34.sp,
                                color = if (it.color == Color.WHITE) Color.White else Color.Black
                            )
                        }
                    }
                }
            }
        }
    }
}

fun pieceToEmoji(p: Piece): String = when (p.type) {
    PieceType.PAWN -> "♟"; PieceType.ROOK -> "♜"; PieceType.KNIGHT -> "♞"
    PieceType.BISHOP -> "♝"; PieceType.QUEEN -> "♛"; PieceType.KING -> "♚"
}

@Composable
fun EffectsOverlay(
    effects: List<CapturingEffect>,
    particles: List<Particle>,
    characters: List<FlyingCharacter>
) {
    val now = System.currentTimeMillis()

    characters.forEach { char ->
        val progress = ((now - char.startTime).toFloat() / char.duration).coerceIn(0f, 1f)
        val x = char.startX + (char.endX - char.startX) * progress
        val y = char.startY + (char.endY - char.startY) * progress
        val alpha = when {
            progress < 0.1f -> progress * 10f
            progress > 0.9f -> (1f - progress) * 10f
            else -> 1f
        }
        Box(Modifier.offset { IntOffset(x.toInt(), y.toInt()) }.alpha(alpha)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(char.emoji, fontSize = 70.sp)
                if (progress in 0.15f..0.85f) {
                    Box(Modifier
                        .background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(8.dp))
                        .padding(6.dp)) {
                        Text(char.message, color = Color.Black, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    Canvas(Modifier.fillMaxSize()) {
        val boardSize = size.minDimension
        val cell = boardSize / 8f
        val offX = (size.width - boardSize) / 2f
        val offY = (size.height - boardSize) / 2f

        effects.forEach { e ->
            val progress = ((now - e.startTime).toFloat() / e.duration).coerceIn(0f, 1f)
            val toX = offX + (e.toSquare.file + 0.5f) * cell
            val toY = offY + ((7 - e.toSquare.rank) + 0.5f) * cell
            val fromX = offX + (e.fromSquare.file + 0.5f) * cell
            val fromY = offY + ((7 - e.fromSquare.rank) + 0.5f) * cell

            when (e.type) {
                CaptureType.LASER_EYES -> {
                    val edgeX = if (toX < size.width / 2) 0f else size.width
                    drawLine(Color.Red.copy(alpha = 1f - progress),
                        Offset(edgeX, toY), Offset(toX, toY),
                        strokeWidth = 14f * (1f - progress * 0.5f))
                    drawLine(Color.Yellow.copy(alpha = 1f - progress),
                        Offset(edgeX, toY), Offset(toX, toY), strokeWidth = 5f)
                    drawCircle(Color.Yellow.copy(alpha = 1f - progress),
                        30f * (1f - progress), Offset(toX, toY))
                }
                CaptureType.SLICE -> {
                    val ang = progress * Math.PI.toFloat() * 2
                    val len = cell * 1.6f
                    drawLine(Color.White.copy(alpha = 1f - progress),
                        Offset(toX - len * cos(ang), toY - len * sin(ang)),
                        Offset(toX + len * cos(ang), toY + len * sin(ang)),
                        strokeWidth = 8f)
                    drawLine(Color.Cyan.copy(alpha = (1f - progress) * 0.7f),
                        Offset(toX - len * 0.6f * cos(ang), toY - len * 0.6f * sin(ang)),
                        Offset(toX + len * 0.6f * cos(ang), toY + len * 0.6f * sin(ang)),
                        strokeWidth = 3f)
                }
                CaptureType.EXPLOSION -> {
                    val r = progress * cell * 2.2f
                    drawCircle(Color(0xFFFFA500).copy(alpha = 1f - progress), r, Offset(toX, toY))
                    drawCircle(Color.Yellow.copy(alpha = (1f - progress) * 0.8f),
                        r * 0.55f, Offset(toX, toY))
                    drawCircle(Color.White.copy(alpha = (1f - progress) * 0.6f),
                        r * 0.25f, Offset(toX, toY))
                }
                CaptureType.DEVOUR -> {
                    val r = sin(progress * Math.PI.toFloat()) * cell
                    drawCircle(Color.Black, r, Offset(toX, toY))
                    drawCircle(Color.Magenta.copy(alpha = 0.55f * (1f - progress)),
                        r * 1.2f, Offset(toX, toY), style = Stroke(4f))
                }
            }
            drawLine(Color(0x55FFFFFF),
                Offset(fromX, fromY), Offset(toX, toY), strokeWidth = 2f)
        }

        particles.forEach { p ->
            val progress = ((now - p.startTime).toFloat() / p.duration).coerceIn(0f, 1f)
            val x = offX + (p.x + 0.5f) * cell + p.vx * progress
            val y = offY + ((7 - p.y) + 0.5f) * cell + p.vy * progress + 900f * progress * progress
            drawCircle(p.color.copy(alpha = 1f - progress),
                p.size * (1f - progress * 0.6f), Offset(x, y))
        }
    }
}

@Composable
fun BombOverlay(timeLeftMs: Long, modifier: Modifier) {
    val sec = timeLeftMs / 1000
    val t = rememberInfiniteTransition(label = "bomb_ov")
    val a by t.animateFloat(0.7f, 1f, infiniteRepeatable(tween(250), RepeatMode.Reverse), label = "a")
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(14.dp
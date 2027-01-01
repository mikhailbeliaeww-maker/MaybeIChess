package com.example.chaoschess

enum class PieceType { PAWN, ROOK, KNIGHT, BISHOP, QUEEN, KING }
enum class Color { WHITE, BLACK }

data class Piece(val type: PieceType, val color: Color)

data class Square(val file: Int, val rank: Int) {
    fun isValid() = file in 0..7 && rank in 0..7
}

data class Move(
    val from: Square, val to: Square,
    val capturedPiece: Piece? = null,
    val isPromotion: Boolean = false,
    val promotionType: PieceType? = null
)

class ChessEngine {
    var board: Array<Array<Piece?>> = Array(8) { Array(8) { null } }
    var turn: Color = Color.WHITE
    var castlingRights = mutableMapOf(
        Pair(Color.WHITE, "K") to true, Pair(Color.WHITE, "Q") to true,
        Pair(Color.BLACK, "K") to true, Pair(Color.BLACK, "Q") to true
    )
    var enPassantTarget: Square? = null
    var halfMoveClock = 0
    var fullMoveNumber = 1

    init { setupInitialPosition() }

    fun setupInitialPosition() {
        board = Array(8) { Array(8) { null } }
        castlingRights = mutableMapOf(
            Pair(Color.WHITE, "K") to true, Pair(Color.WHITE, "Q") to true,
            Pair(Color.BLACK, "K") to true, Pair(Color.BLACK, "Q") to true
        )
        enPassantTarget = null
        turn = Color.WHITE
        for (f in 0..7) {
            board[f][1] = Piece(PieceType.PAWN, Color.WHITE)
            board[f][6] = Piece(PieceType.PAWN, Color.BLACK)
        }
        board[0][0] = Piece(PieceType.ROOK, Color.WHITE)
        board[1][0] = Piece(PieceType.KNIGHT, Color.WHITE)
        board[2][0] = Piece(PieceType.BISHOP, Color.WHITE)
        board[3][0] = Piece(PieceType.QUEEN, Color.WHITE)
        board[4][0] = Piece(PieceType.KING, Color.WHITE)
        board[5][0] = Piece(PieceType.BISHOP, Color.WHITE)
        board[6][0] = Piece(PieceType.KNIGHT, Color.WHITE)
        board[7][0] = Piece(PieceType.ROOK, Color.WHITE)
        board[0][7] = Piece(PieceType.ROOK, Color.BLACK)
        board[1][7] = Piece(PieceType.KNIGHT, Color.BLACK)
        board[2][7] = Piece(PieceType.BISHOP, Color.BLACK)
        board[3][7] = Piece(PieceType.QUEEN, Color.BLACK)
        board[4][7] = Piece(PieceType.KING, Color.BLACK)
        board[5][7] = Piece(PieceType.BISHOP, Color.BLACK)
        board[6][7] = Piece(PieceType.KNIGHT, Color.BLACK)
        board[7][7] = Piece(PieceType.ROOK, Color.BLACK)
    }

    fun pieceAt(sq: Square): Piece? = if (sq.isValid()) board[sq.file][sq.rank] else null

    fun getAllLegalMoves(color: Color): List<Move> {
        val moves = mutableListOf<Move>()
        for (f in 0..7) for (r in 0..7) {
            val p = board[f][r]
            if (p != null && p.color == color) moves.addAll(getLegalMovesFor(Square(f, r)))
        }
        return moves
    }

    fun getLegalMovesFor(from: Square): List<Move> {
        val piece = pieceAt(from) ?: return emptyList()
        val pseudo = getPseudoLegalMoves(from, piece)
        return pseudo.filter { move ->
            val savedBoard = deepCopyBoard()
            val savedTurn = turn
            val savedEP = enPassantTarget
            val savedCastling = castlingRights.toMap()
            applyMoveInternal(move)
            val legal = !isKingInCheck(piece.color)
            board = savedBoard; turn = savedTurn; enPassantTarget = savedEP; castlingRights = savedCastling.toMutableMap()
            legal
        }
    }

    private fun deepCopyBoard(): Array<Array<Piece?>> =
        Array(8) { f -> Array(8) { r -> board[f][r] } }

    private fun getPseudoLegalMoves(from: Square, piece: Piece): List<Move> {
        val moves = mutableListOf<Move>()
        val targets: List<Square> = when (piece.type) {
            PieceType.PAWN -> {
                val dir = if (piece.color == Color.WHITE) 1 else -1
                val startRank = if (piece.color == Color.WHITE) 1 else 6
                val list = mutableListOf<Square>()
                val forward = Square(from.file, from.rank + dir)
                if (forward.isValid() && pieceAt(forward) == null) {
                    list.add(forward)
                    if (from.rank == startRank) {
                        val f2 = Square(from.file, from.rank + 2 * dir)
                        if (pieceAt(f2) == null) list.add(f2)
                    }
                }
                for (df in listOf(-1, 1)) {
                    val cap = Square(from.file + df, from.rank + dir)
                    if (cap.isValid()) {
                        val t = pieceAt(cap)
                        if (t != null && t.color != piece.color) list.add(cap)
                        else if (cap == enPassantTarget) list.add(cap)
                    }
                }
                list
            }
            PieceType.KNIGHT -> listOf(
                Square(from.file + 2, from.rank + 1), Square(from.file + 2, from.rank - 1),
                Square(from.file - 2, from.rank + 1), Square(from.file - 2, from.rank - 1),
                Square(from.file + 1, from.rank + 2), Square(from.file + 1, from.rank - 2),
                Square(from.file - 1, from.rank + 2), Square(from.file - 1, from.rank - 2)
            )
            PieceType.BISHOP -> sliding(from, listOf(Pair(1, 1), Pair(1, -1), Pair(-1, 1), Pair(-1, -1)))
            PieceType.ROOK -> sliding(from, listOf(Pair(1, 0), Pair(-1, 0), Pair(0, 1), Pair(0, -1)))
            PieceType.QUEEN -> sliding(from, listOf(
                Pair(1, 1), Pair(1, -1), Pair(-1, 1), Pair(-1, -1),
                Pair(1, 0), Pair(-1, 0), Pair(0, 1), Pair(0, -1)
            ))
            PieceType.KING -> listOf(
                Square(from.file + 1, from.rank), Square(from.file - 1, from.rank),
                Square(from.file, from.rank + 1), Square(from.file, from.rank - 1),
                Square(from.file + 1, from.rank + 1), Square(from.file - 1, from.rank - 1),
                Square(from.file + 1, from.rank - 1), Square(from.file - 1, from.rank + 1)
            )
        }
        if (piece.type != PieceType.PAWN) {
            for (to in targets) {
                if (!to.isValid()) continue
                val t = pieceAt(to)
                if (t == null || t.color != piece.color) moves.add(Move(from, to, t))
            }
        } else {
            for (to in targets) {
                if (!to.isValid()) continue
                val t = pieceAt(to)
                if (to == enPassantTarget) {
                    moves.add(Move(from, to, pieceAt(Square(to.file, from.rank))))
                } else if (t != null && t.color != piece.color) {
                    val isPromo = (piece.color == Color.WHITE && to.rank == 7) ||
                            (piece.color == Color.BLACK && to.rank == 0)
                    if (isPromo) {
                        for (pt in listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)) {
                            moves.add(Move(from, to, t, isPromotion = true, promotionType = pt))
                        }
                    } else moves.add(Move(from, to, t))
                } else if (t == null) moves.add(Move(from, to, null))
            }
        }
        if (piece.type == PieceType.KING) {
            val rank = if (piece.color == Color.WHITE) 0 else 7
            if (from == Square(4, rank)) {
                if (castlingRights[Pair(piece.color, "K")] == true &&
                    pieceAt(Square(5, rank)) == null && pieceAt(Square(6, rank)) == null
                ) {
                    val rook = pieceAt(Square(7, rank))
                    if (rook?.type == PieceType.ROOK && rook.color == piece.color)
                        moves.add(Move(from, Square(6, rank)))
                }
                if (castlingRights[Pair(piece.color, "Q")] == true &&
                    pieceAt(Square(3, rank)) == null && pieceAt(Square(2, rank)) == null &&
                    pieceAt(Square(1, rank)) == null
                ) {
                    val rook = pieceAt(Square(0, rank))
                    if (rook?.type == PieceType.ROOK && rook.color == piece.color)
                        moves.add(Move(from, Square(2, rank)))
                }
            }
        }
        return moves
    }

    private fun sliding(from: Square, directions: List<Pair<Int, Int>>): List<Square> {
        val result = mutableListOf<Square>()
        for ((df, dr) in directions) {
            var f = from.file + df
            var r = from.rank + dr
            while (f in 0..7 && r in 0..7) {
                result.add(Square(f, r))
                if (board[f][r] != null) break
                f += df; r += dr
            }
        }
        return result
    }

    fun isKingInCheck(color: Color): Boolean {
        var king: Square? = null
        for (f in 0..7) for (r in 0..7) {
            val p = board[f][r]
            if (p?.type == PieceType.KING && p.color == color) { king = Square(f, r); break }
        }
        if (king == null) return false
        val opp = if (color == Color.WHITE) Color.BLACK else Color.WHITE
        for (f in 0..7) for (r in 0..7) {
            val p = board[f][r]
            if (p != null && p.color == opp) {
                if (getPseudoLegalMoves(Square(f, r), p).any { it.to == king }) return true
            }
        }
        return false
    }

    fun applyMoveInternal(move: Move) {
        val piece = board[move.from.file][move.from.rank] ?: return
        board[move.from.file][move.from.rank] = null
        if (piece.type == PieceType.PAWN && move.to == enPassantTarget)
            board[move.to.file][move.from.rank] = null
        if (piece.type == PieceType.KING && kotlin.math.abs(move.to.file - move.from.file) == 2) {
            val rank = move.from.rank
            if (move.to.file == 6) { board[5][rank] = board[7][rank]; board[7][rank] = null }
            else if (move.to.file == 2) { board[3][rank] = board[0][rank]; board[0][rank] = null }
        }
        enPassantTarget = if (piece.type == PieceType.PAWN &&
            kotlin.math.abs(move.to.rank - move.from.rank) == 2
        ) Square(move.from.file, (move.from.rank + move.to.rank) / 2) else null
        board[move.to.file][move.to.rank] = if (move.isPromotion && move.promotionType != null)
            Piece(move.promotionType, piece.color) else piece
        if (piece.type == PieceType.KING) {
            castlingRights[Pair(piece.color, "K")] = false
            castlingRights[Pair(piece.color, "Q")] = false
        }
        if (piece.type == PieceType.ROOK) {
            val homeRank = if (piece.color == Color.WHITE) 0 else 7
            if (move.from == Square(0, homeRank)) castlingRights[Pair(piece.color, "Q")] = false
            if (move.from == Square(7, homeRank)) castlingRights[Pair(piece.color, "K")] = false
        }
        if (piece.type == PieceType.PAWN || move.capturedPiece != null) halfMoveClock = 0
        else halfMoveClock++
        turn = if (turn == Color.WHITE) Color.BLACK else Color.WHITE
        if (turn == Color.WHITE) fullMoveNumber++
    }

    fun applyMove(move: Move): Boolean {
        val moves = getLegalMovesFor(move.from)
        val match = moves.find { it.to == move.to &&
                (!it.isPromotion || it.promotionType == move.promotionType) }
        if (match == null) return false
        applyMoveInternal(match)
        return true
    }

    fun isCheckmate(color: Color) = isKingInCheck(color) && getAllLegalMoves(color).isEmpty()
    fun isStalemate(color: Color) = !isKingInCheck(color) && getAllLegalMoves(color).isEmpty()
}
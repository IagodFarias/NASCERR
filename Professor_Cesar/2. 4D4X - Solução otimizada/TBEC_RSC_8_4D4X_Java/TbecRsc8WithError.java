import java.util.Arrays;

/**
 * Injeta bit-flips em quaisquer das 16 posicoes do TBEC-RSC-8.
 * Semelhante a LpcWithErrror, mas com uma palavra fisica 1-D de 16 bits.
 */
public final class TbecRsc8WithError {
    private final TbecRsc8 original;
    private final int[] positionsZeroBased;
    private final int errorMask;
    private final int receivedWord;
    private final int syndrome;

    /**
     * @param positionsZeroBased posicoes na faixa 0..15, como no simulador LPC.
     *        Para imprimir/consultar o documento, adicionar 1 a cada posicao.
     *        Posicoes repetidas sao proibidas (um bit-flip por celula).
     */
    public TbecRsc8WithError(TbecRsc8 original, int... positionsZeroBased) {
        if (original == null) throw new IllegalArgumentException("Codigo original nulo.");
        this.original = original;
        this.positionsZeroBased = positionsZeroBased.clone();
        int m = 0;
        for (int p : positionsZeroBased) {
            int b = TbecRsc8.bitMaskAtPosition(p);
            if ((m & b) != 0) {
                throw new IllegalArgumentException("Posicao de erro repetida: " + p);
            }
            m |= b;
        }
        this.errorMask = m;
        this.receivedWord = original.getCodeword() ^ m;
        this.syndrome = TbecRsc8.syndrome(receivedWord);
    }

    public TbecRsc8 getOriginal() { return original; }
    public int getReceivedWord() { return receivedWord; }
    public int getReceivedData() { return (receivedWord >>> 8) & 0xFF; }
    public int getErrorMask() { return errorMask; }
    public int getSyndrome() { return syndrome; }
    public int[] getErrorPositionsZeroBased() { return positionsZeroBased.clone(); }

    @Override public String toString() {
        int[] oneBased = Arrays.stream(positionsZeroBased).map(x -> x + 1).toArray();
        return "Bits invertidos (posicoes 1..16): " + Arrays.toString(oneBased)
             + "\nOriginal : " + TbecRsc8.prettyCodeword(original.getCodeword())
             + "\nRecebida : " + TbecRsc8.prettyCodeword(receivedWord)
             + "\nMascara  : " + TbecRsc8.prettyCodeword(errorMask)
             + "\nSindrome : " + TbecRsc8.bits(syndrome >>> 4, 4)
             + " | " + TbecRsc8.bits(syndrome & 0xF, 4);
    }
}

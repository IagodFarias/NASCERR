/**
 * Codificador da proposta TBEC-RSC-8 (8 bits de dados, 8 de redundancia).
 *
 * ATENCAO: adaptacao de engenharia descrita no documento
 * "TBEC-RSC para palavras de 8 bits" (19/11/2026), NAO e o TBEC-RSC
 * (16,32) publicado em IEEE TVLSI (2023).
 *
 * Organizacao fisica, da esquerda para a direita (posicoes 1..16):
 * A1 B1 A2 B2 A3 B3 A4 B4 | D1 D2 D3 D4 | XA13 XA24 XB13 XB24
 *
 * Internamente: o bit da posicao 1 e o bit 15 de um int de 16 bits.
 */
public final class TbecRsc8 {
    public static final int DATA_BITS = 8;
    public static final int REDUNDANCY_BITS = 8;
    public static final int CODEWORD_BITS = 16;

    // Equacoes de redundancia implementadas com XORs diretos.
    // Nenhuma LUT de sindromes, mascaras indexadas ou ROM e necessaria.

    private final int data;
    private final int redundancy;
    private final int codeword;

    public TbecRsc8(int data) {
        if (data < 0 || data > 0xFF) {
            throw new IllegalArgumentException("Os dados devem estar entre 0 e 255.");
        }
        this.data = data;
        this.redundancy = computeRedundancy(data);
        this.codeword = (data << 8) | redundancy;
    }

    public int getData() { return data; }
    public int getRedundancy() { return redundancy; }
    public int getCodeword() { return codeword; }

    /** Calcula as oito equacoes XOR do documento de especificacao. */
    public static int computeRedundancy(int data) {
        if ((data & ~0xFF) != 0) {
            throw new IllegalArgumentException("Dado fora de 8 bits: " + data);
        }
        int a1 = (data >>> 7) & 1, b1 = (data >>> 6) & 1;
        int a2 = (data >>> 5) & 1, b2 = (data >>> 4) & 1;
        int a3 = (data >>> 3) & 1, b3 = (data >>> 2) & 1;
        int a4 = (data >>> 1) & 1, b4 = data & 1;
        int d1 = a1 ^ b2 ^ a3;
        int d2 = a2 ^ b1 ^ a4;
        int d3 = a3 ^ b4 ^ b1;
        int d4 = a4 ^ b3 ^ b2;
        int xa13 = a1 ^ a3, xa24 = a2 ^ a4;
        int xb13 = b1 ^ b3, xb24 = b2 ^ b4;
        return (d1 << 7) | (d2 << 6) | (d3 << 5) | (d4 << 4)
             | (xa13 << 3) | (xa24 << 2) | (xb13 << 1) | xb24;
    }

    /** H = [Q | I8]; calcula Q pela resposta do encoder a vetores unitarios. */
    public static int[][] parityCheckMatrix() {
        int[][] h = new int[REDUNDANCY_BITS][CODEWORD_BITS];
        for (int col = 0; col < DATA_BITS; col++) {
            int redundancy = computeRedundancy(1 << (DATA_BITS - 1 - col));
            for (int row = 0; row < REDUNDANCY_BITS; row++) {
                h[row][col] = (redundancy >>> (REDUNDANCY_BITS - 1 - row)) & 1;
            }
        }
        for (int row = 0; row < REDUNDANCY_BITS; row++) {
            h[row][DATA_BITS + row] = 1;
        }
        return h;
    }

    /** Sindrome s = H.r^T = redundancia_recebida XOR f(dados_recebidos). */
    public static int syndrome(int receivedWord) {
        if ((receivedWord & ~0xFFFF) != 0) {
            throw new IllegalArgumentException("Palavra fora de 16 bits: " + receivedWord);
        }
        int receivedData = (receivedWord >>> 8) & 0xFF;
        int receivedRedundancy = receivedWord & 0xFF;
        return receivedRedundancy ^ computeRedundancy(receivedData);
    }

    public static int bitMaskAtPosition(int positionZeroBased) {
        if (positionZeroBased < 0 || positionZeroBased >= CODEWORD_BITS) {
            throw new IllegalArgumentException("Posicao Java deve pertencer a [0,15].");
        }
        return 1 << (15 - positionZeroBased);
    }

    public static String bits(int number, int width) {
        if (width < 1 || width > 31) throw new IllegalArgumentException("Largura invalida.");
        StringBuilder out = new StringBuilder(width);
        for (int bit = width - 1; bit >= 0; bit--) {
            out.append(((number >>> bit) & 1) == 1 ? '1' : '0');
        }
        return out.toString();
    }

    public static String prettyCodeword(int word) {
        String s = bits(word, 16);
        return s.substring(0, 8) + " | " + s.substring(8, 12) + " | " + s.substring(12);
    }

    @Override public String toString() {
        return "Dado: " + bits(data, 8) + " (" + data + ")"
             + "\nRedundancia: " + bits(redundancy, 8)
             + "\nPalavra-codigo: " + prettyCodeword(codeword)
             + "\nSindrome sem falhas: " + bits(syndrome(codeword), 8);
    }
}

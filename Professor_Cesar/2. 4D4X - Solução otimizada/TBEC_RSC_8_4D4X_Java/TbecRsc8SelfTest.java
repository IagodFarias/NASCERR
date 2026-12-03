import java.util.HashSet;
import java.util.Set;

/** Valida a implementacao sem LUT independentemente de sua classificacao. */
public final class TbecRsc8SelfTest {
    private TbecRsc8SelfTest() { }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError("FALHA: " + description);
    }

    public static void validate() {
        check(TbecRsc8.computeRedundancy(0xE5) == 0x9D,
            "Exemplo do documento: 11100101 -> 10011101");
        int[][] h = TbecRsc8.parityCheckMatrix();
        for (int d = 0; d < 256; d++) {
            TbecRsc8 code = new TbecRsc8(d);
            check(TbecRsc8.syndrome(code.getCodeword()) == 0, "H.c^T=0 para dado=" + d);
            for (int row = 0; row < 8; row++) {
                int parity = 0;
                for (int col = 0; col < 16; col++) {
                    int bit = (code.getCodeword() >>> (15 - col)) & 1;
                    parity ^= h[row][col] & bit;
                }
                check(parity == 0, "H.c^T por produto matricial, dado=" + d);
            }
        }
        int minDistance = 16;
        for (int d = 1; d < 256; d++) {
            minDistance = Math.min(minDistance, Integer.bitCount(new TbecRsc8(d).getCodeword()));
        }
        check(minDistance == 3, "Distancia minima deve ser 3");

        long tests = 0;
        Set<Integer> uniqueSyndromes = new HashSet<Integer>();
        for (int length = 1; length <= 3; length++) {
            for (int start = 0; start <= 16 - length; start++) {
                int patterns = length <= 2 ? 1 : (1 << (length - 2));
                for (int interior = 0; interior < patterns; interior++) {
                    int mask = DecoderTbecRsc8.burstMask(start, length, interior);
                    int s = TbecRsc8.syndrome(mask);
                    check(s != 0 && uniqueSyndromes.add(s),
                        "Sindrome de burst nao nula e sem colisao: " + TbecRsc8.bits(mask, 16));
                    for (int d = 0; d < 256; d++) {
                        int received = new TbecRsc8(d).getCodeword() ^ mask;
                        DecoderTbecRsc8.DecodeResult answer = DecoderTbecRsc8.decode(received);
                        check(answer.syndrome == s, "Sindrome independente da mensagem");
                        check(answer.isRecognized(), "Burst deve ser reconhecido");
                        check(answer.correctedData == d, "Burst nao corrigido: dado=" + d
                            + " mascara=" + TbecRsc8.bits(mask, 16));
                        tests++;
                    }
                }
            }
        }
        check(uniqueSyndromes.size() == 59 && tests == 15104, "59 sindromes e 15104 testes");

        int classified = 0;
        for (int s = 1; s <= 255; s++) {
            DecoderTbecRsc8.DecodeResult result = DecoderTbecRsc8.decode(s);
            boolean expected = uniqueSyndromes.contains(s); // apenas no teste, NAO no decoder
            check(result.isRecognized() == expected, "Classificacao s=" + s);
            if (result.isRecognized()) classified++;
        }
        check(classified == 59, "Exatamente 59 sindromes reconhecidas");
        System.out.println("AUTOTESTE OK: H.c^T=0 (256 palavras), d_min=3,");
        System.out.println("  59/59 padroes de burst identificados; 15.104/15.104 dados recuperados;");
        System.out.println("  das 255 sindromes nao nulas, 59 aceitas e 196 recusadas.");
    }
    public static void main(String[] args) { validate(); }
}

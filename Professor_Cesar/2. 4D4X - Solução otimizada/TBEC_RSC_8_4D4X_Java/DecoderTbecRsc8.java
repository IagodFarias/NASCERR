/**
 * Decodificador do TBEC-RSC-8 SEM TABELA (LUT) de sindromes.
 *
 * Ideia: usar sX para formular 3 hipoteses (R1, R2, R3) de erros nos
 * dados. Para cada hipotese, os bits D restantes sao determinados por
 * sD XOR D(hipotese). A hipotese e aceita somente quando a mascara de
 * erros reconstruida cabe numa janela de ate 3 posicoes fisicas.
 *
 * Tambem trata erros exclusivamente na redundancia sem alterar dados.
 * Nao faz consulta a nenhum vetor, tabela, dicionario ou switch de
 * sindromes. Ha apenas as equacoes XOR de codificacao, tres hipoteses
 * de regiao e uma verificacao logica de comprimento do burst.
 *
 * Modelo garantido por teste: UNICO burst de comprimento <= 3 em 16
 * posicoes. A classificacao nao e garantia para falhas arbitrarias.
 */
public final class DecoderTbecRsc8 {
    public enum Region { R1, R2, R3, SEM_DADOS, NAO_IDENTIFICADA }
    public enum Status { SEM_SINDROME, CORRECAO_APLICADA, APENAS_REDUNDANCIA, NAO_CLASSIFICADA }

    private DecoderTbecRsc8() { }

    /** Construcao de bursts para gerador de erros (NAO para decodificar). */
    public static int burstMask(int startZeroBased, int length, int interiorPattern) {
        if (length < 1 || length > 16 || startZeroBased < 0 || startZeroBased + length > 16) {
            throw new IllegalArgumentException("Comprimento/inicio de burst invalidos.");
        }
        int possibilities = length <= 2 ? 1 : 1 << (length - 2);
        if (interiorPattern < 0 || interiorPattern >= possibilities) {
            throw new IllegalArgumentException("Padrao interno invalido.");
        }
        int m = TbecRsc8.bitMaskAtPosition(startZeroBased);
        if (length >= 2) m |= TbecRsc8.bitMaskAtPosition(startZeroBased + length - 1);
        for (int j = 0; j < length - 2; j++) {
            if ((interiorPattern & (1 << (length - 3 - j))) != 0) {
                m |= TbecRsc8.bitMaskAtPosition(startZeroBased + j + 1);
            }
        }
        return m;
    }

    /**
     * Teste de um unico burst de comprimento no maximo 3.
     * Uma mascara nao nula E satisfaz a condicao se todos os bits '1'
     * pertencem a {b, 2b, 4b}, sendo b seu bit '1' menos significativo.
     * Ex.: 101 e 111 sao aceitos; 1001 nao.
     */
    public static boolean fitsSingleBurst3(int errorMask) {
        if (errorMask <= 0 || (errorMask & ~0xFFFF) != 0) return false;
        int b = errorMask & -errorMask; // isola 1 menos significativo
        int window = b | (b << 1) | (b << 2);
        return (errorMask & ~window) == 0;
    }

    /** Recupera mascara de bits dos DADOS que corresponde a sX na regiao. */
    private static int dataMaskForRegion(int sx, Region region) {
        int a13 = (sx >>> 3) & 1, a24 = (sx >>> 2) & 1;
        int b13 = (sx >>> 1) & 1, b24 = sx & 1;
        switch (region) {
            case R1:
                return (a13 << 7) | (b13 << 6) | (a24 << 5) | (b24 << 4);
            case R2:
                return (a13 << 3) | (b13 << 2) | (a24 << 1) | b24;
            case R3:
                return (a24 << 5) | (b24 << 4) | (a13 << 3) | (b13 << 2);
            default:
                throw new IllegalArgumentException("Regiao sem dados: " + region);
        }
    }

    /**
     * As quatro verificacoes D aplicadas a uma hipotese de erro nos dados.
     * Expressoes XOR explicitas: nao utiliza tabela nem percursos indexados.
     */
    private static int diagonalSyndromeForDataError(int d) {
        int a1 = (d >>> 7) & 1, b1 = (d >>> 6) & 1;
        int a2 = (d >>> 5) & 1, b2 = (d >>> 4) & 1;
        int a3 = (d >>> 3) & 1, b3 = (d >>> 2) & 1;
        int a4 = (d >>> 1) & 1, b4 = d & 1;
        int d1 = a1 ^ b2 ^ a3;
        int d2 = a2 ^ b1 ^ a4;
        int d3 = a3 ^ b4 ^ b1;
        int d4 = a4 ^ b3 ^ b2;
        return (d1 << 3) | (d2 << 2) | (d3 << 1) | d4;
    }

    /**
     * Uma regiao candidata e valida quando a mascara de erros total,
     * incluindo controles D eventualmente corrompidos, forma um burst
     * de comprimento <= 3. Para o modelo, sX nao pode conter erros de X
     * quando ha erros de dados: as regioes sao fisicamente separadas
     * por quatro bits D.
     */
    private static boolean candidateIsAValidBurst(int syndrome, int dataMask) {
        if (dataMask == 0) return false;
        int residualD = (syndrome >>> 4) ^ diagonalSyndromeForDataError(dataMask);
        int errorMask = (dataMask << 8) | (residualD << 4);
        return fitsSingleBurst3(errorMask);
    }

    /** Sem LUT: testa 3 hipoteses de regiao em ordem deterministica. */
    public static DecodeResult decode(int receivedWord) {
        int s = TbecRsc8.syndrome(receivedWord);
        int dReceived = (receivedWord >>> 8) & 0xFF;
        if (s == 0) {
            return new DecodeResult(receivedWord, dReceived, s,
                    Region.NAO_IDENTIFICADA, Status.SEM_SINDROME, 0);
        }

        // Quando os erros afetaram so a redundancia, s=eRedundancia.
        if (fitsSingleBurst3(s)) {
            return new DecodeResult(receivedWord, dReceived, s,
                    Region.SEM_DADOS, Status.APENAS_REDUNDANCIA, 0);
        }

        int sx = s & 0x0F;
        int maskR1 = dataMaskForRegion(sx, Region.R1);
        if (candidateIsAValidBurst(s, maskR1)) {
            return new DecodeResult(receivedWord, dReceived ^ maskR1, s,
                    Region.R1, Status.CORRECAO_APLICADA, maskR1);
        }
        int maskR2 = dataMaskForRegion(sx, Region.R2);
        if (candidateIsAValidBurst(s, maskR2)) {
            return new DecodeResult(receivedWord, dReceived ^ maskR2, s,
                    Region.R2, Status.CORRECAO_APLICADA, maskR2);
        }
        int maskR3 = dataMaskForRegion(sx, Region.R3);
        if (candidateIsAValidBurst(s, maskR3)) {
            return new DecodeResult(receivedWord, dReceived ^ maskR3, s,
                    Region.R3, Status.CORRECAO_APLICADA, maskR3);
        }
        return new DecodeResult(receivedWord, dReceived, s,
                Region.NAO_IDENTIFICADA, Status.NAO_CLASSIFICADA, 0);
    }

    public static DecodeResult decode(TbecRsc8WithError received) {
        return decode(received.getReceivedWord());
    }

    public static final class DecodeResult {
        public final int receivedWord;
        public final int correctedData;
        public final int syndrome;
        public final Region region;
        public final Status status;
        public final int appliedDataMask;

        private DecodeResult(int receivedWord, int correctedData, int syndrome,
                             Region region, Status status, int appliedDataMask) {
            this.receivedWord = receivedWord;
            this.correctedData = correctedData;
            this.syndrome = syndrome;
            this.region = region;
            this.status = status;
            this.appliedDataMask = appliedDataMask;
        }

        public int correctedWord() {
            // Sem reescrever bits de redundancia, como no decodificador anterior.
            return (correctedData << 8) | (receivedWord & 0xFF);
        }
        public boolean isRecognized() {
            return status != Status.NAO_CLASSIFICADA && status != Status.SEM_SINDROME;
        }
        @Override public String toString() {
            return "Sindrome D|X = " + TbecRsc8.bits(syndrome >>> 4, 4) + "|"
                + TbecRsc8.bits(syndrome & 15, 4)
                + "\nRegiao = " + region + ", estado = " + status
                + "\nMascara de correcao (dados) = " + TbecRsc8.bits(appliedDataMask, 8)
                + "\nDados corrigidos = " + TbecRsc8.bits(correctedData, 8)
                + "\nPalavra apos correcao de dados = " + TbecRsc8.prettyCodeword(correctedWord());
        }
    }
}

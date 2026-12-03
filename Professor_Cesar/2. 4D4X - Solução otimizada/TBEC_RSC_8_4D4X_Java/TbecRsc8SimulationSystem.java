import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Simulador inspirado em LpcSimulationSystem.java.
 * Testa (i) combinacoes arbitrarias com k bit-flips e (ii) bursts
 * de comprimento L (primeiro e ultimo bits errados; interior livre).
 * Resultados sao contabilizados sobre os DADOS de 8 bits; metricas de
 * recuperacao da palavra fisica completa sao relatadas separadamente.
 */
public final class TbecRsc8SimulationSystem {
    private static final class Options {
        int data = 0;
        int firstPosition = 1;  // interface CLI: posicoes inclusivas 1..16
        int lastPosition = 16;
        int maxErrors = 7;
        int maxBurst = 8;
        boolean allData = false;
        boolean validation = true;
        boolean verbose = false;
        boolean demo = false;
        boolean printH = false;
        int[] positions = null;
        String only = "both";
        String csvFile = null;
    }

    private static final class Stats {
        final String type;
        final int parameter;
        long total = 0;
        long dataRecovered = 0;
        long dataNotRecovered = 0;
        long correctedDataErrors = 0;
        long fullWordRestored = 0;
        long classified = 0;
        long notClassified = 0;
        long silentPatterns = 0;
        long wronglyChangedIntactData = 0;
        String firstFailure = null;

        Stats(String type, int parameter) {
            this.type = type;
            this.parameter = parameter;
        }

        void record(int initialData, int errorMask, DecoderTbecRsc8.DecodeResult result) {
            int originalWord = new TbecRsc8(initialData).getCodeword();
            int receivedWord = originalWord ^ errorMask;
            int receivedData = (receivedWord >>> 8) & 0xFF;
            total++;
            if (result.correctedData == initialData) dataRecovered++;
            else {
                dataNotRecovered++;
                if (firstFailure == null) {
                    firstFailure = "Dados=" + TbecRsc8.bits(initialData, 8)
                        + ", erro=" + TbecRsc8.bits(errorMask, 16)
                        + ", recebido=" + TbecRsc8.bits(receivedData, 8)
                        + ", sindrome=" + TbecRsc8.bits(result.syndrome, 8)
                        + ", regiao=" + result.region
                        + ", saida=" + TbecRsc8.bits(result.correctedData, 8);
                }
            }
            if (receivedData != initialData && result.correctedData == initialData) correctedDataErrors++;
            if (result.correctedWord() == originalWord) fullWordRestored++;
            if (result.isRecognized()) classified++;
            if (result.status == DecoderTbecRsc8.Status.NAO_CLASSIFICADA) notClassified++;
            if (errorMask != 0 && result.syndrome == 0) silentPatterns++;
            if (receivedData == initialData && result.correctedData != initialData) wronglyChangedIntactData++;
        }

        double successRate() { return total == 0 ? 0 : (100.0 * dataRecovered) / total; }

        void print(boolean verbose) {
            System.out.printf(Locale.ROOT,
                "%-10s %2d | %8d | %8d | %8d | %7.2f%% | %7d | %7d | %7d%n",
                type, parameter, total, dataRecovered, dataNotRecovered,
                successRate(), notClassified, silentPatterns, wronglyChangedIntactData);
            if (verbose && firstFailure != null) System.out.println("    Primeira falha: " + firstFailure);
        }

        String asCsv() {
            return type + "," + parameter + "," + total + "," + dataRecovered + ","
                + dataNotRecovered + "," + String.format(Locale.ROOT, "%.6f", successRate())
                + "," + classified + "," + notClassified + "," + silentPatterns
                + "," + wronglyChangedIntactData + "," + correctedDataErrors
                + "," + fullWordRestored;
        }
    }

    private TbecRsc8SimulationSystem() { }

    private static int parseWord(String s) {
        int v;
        if (s.matches("[01]{8}")) v = Integer.parseInt(s, 2);
        else if (s.startsWith("0x") || s.startsWith("0X")) v = Integer.parseInt(s.substring(2), 16);
        else v = Integer.parseInt(s);
        if (v < 0 || v > 255) throw new IllegalArgumentException("Dado fora de 8 bits: " + s);
        return v;
    }

    private static int[] parsePositions(String s) {
        if (s.isEmpty()) return new int[0];
        String[] fragments = s.split(",");
        int[] zeroBased = new int[fragments.length];
        for (int i = 0; i < fragments.length; i++) {
            int p = Integer.parseInt(fragments[i].trim());
            if (p < 1 || p > 16) throw new IllegalArgumentException("Posicao fisica deve pertencer a 1..16.");
            zeroBased[i] = p - 1;
        }
        return zeroBased;
    }

    private static Options parseArgs(String[] args) {
        Options opt = new Options();
        for (String a : args) {
            if (a.equals("--help") || a.equals("-h")) {
                printHelp();
                System.exit(0);
            } else if (a.equals("--all-data")) opt.allData = true;
            else if (a.equals("--skip-validation")) opt.validation = false;
            else if (a.equals("--verbose")) opt.verbose = true;
            else if (a.equals("--demo")) opt.demo = true;
            else if (a.equals("--show-h")) opt.printH = true;
            else if (a.startsWith("--positions=")) opt.positions = parsePositions(a.substring(12));
            else if (a.startsWith("--data=")) opt.data = parseWord(a.substring(7));
            else if (a.startsWith("--first=")) opt.firstPosition = Integer.parseInt(a.substring(8));
            else if (a.startsWith("--last=")) opt.lastPosition = Integer.parseInt(a.substring(7));
            else if (a.startsWith("--max-errors=")) opt.maxErrors = Integer.parseInt(a.substring(13));
            else if (a.startsWith("--max-burst=")) opt.maxBurst = Integer.parseInt(a.substring(12));
            else if (a.startsWith("--only=")) opt.only = a.substring(7);
            else if (a.startsWith("--csv=")) opt.csvFile = a.substring(6);
            else throw new IllegalArgumentException("Opcao desconhecida: " + a);
        }
        if (opt.firstPosition < 1 || opt.lastPosition > 16 || opt.firstPosition > opt.lastPosition) {
            throw new IllegalArgumentException("Use 1 <= --first <= --last <= 16.");
        }
        if (opt.maxErrors < 0 || opt.maxErrors > opt.lastPosition - opt.firstPosition + 1) {
            throw new IllegalArgumentException("--max-errors fora do intervalo selecionado.");
        }
        if (opt.maxBurst < 1 || opt.maxBurst > opt.lastPosition - opt.firstPosition + 1) {
            throw new IllegalArgumentException("--max-burst fora do intervalo selecionado.");
        }
        if (!opt.only.equals("both") && !opt.only.equals("arbitrary") && !opt.only.equals("burst")) {
            throw new IllegalArgumentException("--only aceita both, arbitrary ou burst.");
        }
        return opt;
    }

    private static void printHelp() {
        System.out.println("Simulador Java da proposta TBEC-RSC-8 (8 bits de dados + 8 de redundancia)\n"
            + "Uso: java TbecRsc8SimulationSystem [opcoes]\n"
            + "  --data=11100101      palavra binaria (8 bits); aceita tambem 0xE5 ou 229\n"
            + "  --all-data           repete as simulacoes para os 256 dados possiveis\n"
            + "  --first=1 --last=16 intervalo FISICO de erro, inclusivo, posicoes 1..16\n"
            + "  --max-errors=7       enumeracao de 0 a 7 erros arbitrarios (padrao)\n"
            + "  --max-burst=8        comprimentos de burst de 1 a 8 (padrao)\n"
            + "  --only=both          both | arbitrary | burst\n"
            + "  --csv=saida.csv      exporta resultados em CSV\n"
            + "  --verbose            mostra primeira falha de cada grupo\n"
            + "  --skip-validation    pula a verificacao exaustiva 256 x 59\n"
            + "  --demo               mostra os quatro exemplos do documento e sai\n"
            + "  --positions=2,3,4    injeta erros nessas posicoes (1..16) e detalha\n"
            + "  --show-h             imprime H=[Q|I8] e sai\n"
            + "  --help               esta ajuda\n"
            + "Indices 1..16 na interface (documento); indices 0..15 na API Java.\n"
            + "ATENCAO: fora de um unico burst com L<=3, nao ha garantia de correcao.");
    }

    /** Repeticao por dados independentes, em vez de usar somente palavra 00000000. */
    private static void evaluate(int mask, Stats stat, Options opt) {
        int from = opt.allData ? 0 : opt.data;
        int to = opt.allData ? 255 : opt.data;
        for (int d = from; d <= to; d++) {
            TbecRsc8 code = new TbecRsc8(d);
            DecoderTbecRsc8.DecodeResult result = DecoderTbecRsc8.decode(code.getCodeword() ^ mask);
            stat.record(d, mask, result);
        }
    }

    private static void enumerateCombinations(int next, int remaining, int end,
                                               int mask, Stats stat, Options opt) {
        if (remaining == 0) {
            evaluate(mask, stat, opt);
            return;
        }
        for (int p = next; p <= end - remaining + 1; p++) {
            enumerateCombinations(p + 1, remaining - 1, end,
                mask | TbecRsc8.bitMaskAtPosition(p - 1), stat, opt);
        }
    }

    private static List<Stats> simulate(Options opt) {
        List<Stats> rows = new ArrayList<>();
        System.out.println("\nTipo       K/L |    Testes |   Sucesso |    Falha | Recuperacao |  NaoClas | Silencio | DanoNovo");
        System.out.println("------------------------------------------------------------------------------------------------");
        if (opt.only.equals("both") || opt.only.equals("arbitrary")) {
            for (int k = 0; k <= opt.maxErrors; k++) {
                Stats st = new Stats("Arbitrario", k);
                enumerateCombinations(opt.firstPosition, k, opt.lastPosition, 0, st, opt);
                st.print(opt.verbose);
                rows.add(st);
            }
        }
        if (opt.only.equals("both") || opt.only.equals("burst")) {
            for (int length = 1; length <= opt.maxBurst; length++) {
                Stats st = new Stats("Burst", length);
                for (int p = opt.firstPosition; p + length - 1 <= opt.lastPosition; p++) {
                    int patterns = length <= 2 ? 1 : 1 << (length - 2);
                    for (int interior = 0; interior < patterns; interior++) {
                        int mask = DecoderTbecRsc8.burstMask(p - 1, length, interior);
                        evaluate(mask, st, opt);
                    }
                }
                st.print(opt.verbose);
                rows.add(st);
            }
        }
        return rows;
    }

    private static void showCustom(int data, int[] positionsZeroBased) {
        TbecRsc8 original = new TbecRsc8(data);
        TbecRsc8WithError rx = new TbecRsc8WithError(original, positionsZeroBased);
        DecoderTbecRsc8.DecodeResult result = DecoderTbecRsc8.decode(rx);
        System.out.println("\nSIMULACAO MANUAL\n" + rx + "\n" + result);
        System.out.println("Dados originais : " + TbecRsc8.bits(data, 8));
        System.out.println("Dados recuperados corretamente: " + (result.correctedData == data));
        System.out.println("Palavra fisica restaurada integralmente: "
            + (result.correctedWord() == original.getCodeword()));
    }

    private static void showMatrixH() {
        int[][] h = TbecRsc8.parityCheckMatrix();
        System.out.println("Matriz H (8x16) = [Q | I8]");
        for (int[] row : h) {
            for (int col = 0; col < 16; col++) {
                if (col == 8) System.out.print(" | ");
                System.out.print(row[col]);
                if (col < 15) System.out.print(' ');
            }
            System.out.println();
        }
    }

    private static void showDemo() {
        TbecRsc8 code = new TbecRsc8(0xE5);
        System.out.println("EXEMPLOS DO DOCUMENTO TBEC-RSC-8\n" + code);
        int[][] positionGroups = {
            {2, 3, 4},  // R1: 111
            {3, 5},     // R3: 101, posicao 4 sem erro
            {12, 13, 14}, // somente redundancia
            {8, 9, 10}   // dado+controle
        };
        for (int[] group : positionGroups) {
            int[] zeroBased = new int[group.length];
            for (int i = 0; i < group.length; i++) zeroBased[i] = group[i] - 1;
            TbecRsc8WithError rx = new TbecRsc8WithError(code, zeroBased);
            DecoderTbecRsc8.DecodeResult r = DecoderTbecRsc8.decode(rx);
            System.out.println("\n---------------- EXEMPLO ----------------\n" + rx + "\n" + r);
            System.out.println("Dados recuperados corretamente: " + (r.correctedData == code.getData()));
        }
    }

    private static void exportCsv(String filename, List<Stats> rows) throws IOException {
        try (BufferedWriter out = Files.newBufferedWriter(Paths.get(filename), StandardCharsets.UTF_8)) {
            out.write("tipo,k_ou_comprimento,total,sucesso_dados,falha_dados,percentual_sucesso," 
                + "sindromes_classificadas,sindromes_nao_classificadas,erros_silenciosos," 
                + "corrupcao_introduzida_em_dados_intactos,erros_de_dados_corrigidos," 
                + "palavra_fisica_integralmente_restaurada\n");
            for (Stats row : rows) { out.write(row.asCsv()); out.newLine(); }
        }
    }

    public static void main(String[] args) throws Exception {
        Options opt = parseArgs(args);
        if (opt.demo) { showDemo(); return; }
        if (opt.positions != null) { showCustom(opt.data, opt.positions); return; }
        if (opt.printH) { showMatrixH(); return; }
        System.out.println("TBEC-RSC-8: [A1 B1 A2 B2 A3 B3 A4 B4 | D1..D4 | XA13 XA24 XB13 XB24]");
        System.out.println("Nao e o TBEC-RSC (16,32) publicado. Decodificador sem LUT; verifica bursts L<=3.");
        System.out.println("Intervalo de injecao: " + opt.firstPosition + ".." + opt.lastPosition
            + "; dados: " + (opt.allData ? "todos os 256 valores" : TbecRsc8.bits(opt.data, 8)));
        if (opt.validation) TbecRsc8SelfTest.validate();
        List<Stats> results = simulate(opt);
        System.out.println("\nLegenda: Sucesso/Falha avaliam SOMENTE os 8 bits de dados.");
        System.out.println("NaoClas = sindrome nao reconhecida pelas equacoes; Silencio = erro nao nulo com sindrome zero;");
        System.out.println("DanoNovo = dados inicialmente intactos que foram corrompidos pelo decodificador.");
        System.out.println("A redundancia NAO e reescrita automaticamente na saida do decodificador.");
        if (opt.csvFile != null) {
            exportCsv(opt.csvFile, results);
            System.out.println("CSV gravado: " + opt.csvFile);
        }
    }
}

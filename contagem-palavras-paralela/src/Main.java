import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Framework de teste: executa SerialCPU, ParallelCPU (com 1, 2, 4... threads) e ParallelGPU
 * em vários textos e palavras, repete cada execução, confere se as contagens batem e grava
 * os tempos em CSV. No final chama o graficos.py (Python + matplotlib).
 *
 * Uso:
 *   java Main                         -> bateria completa de testes (gera CSVs e gráficos)
 *   java Main rapido                  -> bateria curta, só para conferir se tudo funciona
 *   java Main semgraficos             -> bateria completa sem chamar o Python
 *   java Main arquivo.txt palavra     -> conta a palavra no arquivo com os 3 métodos
 */
public class Main {

    // ===================== CONFIGURAÇÃO DOS TESTES =====================
    static final String[] AMOSTRAS = {
        "amostras/Dracula-165307.txt",
        "amostras/MobyDick-217452.txt",
        "amostras/DonQuixote-388208.txt",
    };
    /** Textos maiores gerados juntando as 3 amostras N vezes (para ver o efeito do tamanho da entrada). */
    static final int[] COPIAS = {2, 5, 20};
    /** Palavras de natureza diferente: comum em inglês, comum em espanhol (Dom Quixote) e rara. */
    static final String[] PALAVRAS = {"the", "que", "vampire"};
    /** Execuções medidas de cada configuração (o enunciado pede no mínimo 3). */
    static final int REPETICOES = 5;
    /** Execuções descartadas antes de medir (aquecimento da JIT do Java e do driver da GPU). */
    static final int AQUECIMENTO = 2;
    // ===================================================================

    static final int NUCLEOS = Runtime.getRuntime().availableProcessors();

    /** Uma execução medida. */
    static class Medicao {
        String arquivo, palavra, metodo;
        double tamanhoMb, tempoMs, transferenciaMs, kernelMs;
        int caracteres, threads, repeticao, ocorrencias;
    }

    interface Contagem {
        int executar() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        boolean rapido = temArgumento(args, "rapido");
        boolean semGraficos = temArgumento(args, "semgraficos");
        if (args.length >= 2 && !rapido && !semGraficos) {
            try {
                execucaoUnica(args[0], args[1]);
            } catch (java.nio.file.NoSuchFileException e) {
                System.out.println("Arquivo não encontrado: " + e.getFile());
            } catch (IllegalArgumentException e) {
                System.out.println(e.getMessage());
            }
            return;
        }
        bateriaDeTestes(rapido);
        if (!semGraficos) {
            chamarPython();
        }
    }

    // ------------------------------------------------------------------
    // Modo 1: um arquivo e uma palavra, saída no formato pedido no enunciado
    // ------------------------------------------------------------------
    static void execucaoUnica(String arquivo, String palavra) throws Exception {
        char[] texto = Texto.lerArquivo(arquivo); // leitura do disco fica fora do tempo medido
        System.out.printf("Arquivo: %s | palavra: \"%s\" | %d núcleos lógicos%n", arquivo, palavra, NUCLEOS);
        System.out.println("(tempo = média de 5 execuções, depois de 5 de aquecimento)\n");

        rodarEImprimir("SerialCPU", "", () -> SerialCPU.contar(texto, palavra));
        rodarEImprimir("ParallelCPU", " (" + NUCLEOS + " threads)", () -> ParallelCPU.contar(texto, palavra, NUCLEOS));
        if (ParallelGPU.inicializar()) {
            rodarEImprimir("ParallelGPU", " (" + ParallelGPU.getNomeDispositivo() + ")",
                    () -> ParallelGPU.contar(texto, palavra));
        } else {
            System.out.println("ParallelGPU: OpenCL indisponível nesta máquina (" + ParallelGPU.getErroInicializacao() + ")");
        }
    }

    static void rodarEImprimir(String metodo, String extra, Contagem contagem) throws Exception {
        for (int i = 0; i < 5; i++) {
            contagem.executar(); // aquecimento
        }
        int ocorrencias = 0;
        long inicio = System.nanoTime();
        for (int i = 0; i < 5; i++) {
            ocorrencias = contagem.executar();
        }
        double ms = (System.nanoTime() - inicio) / 1e6 / 5;
        System.out.printf("%s: %d ocorrências em %.2f ms%s%n", metodo, ocorrencias, ms, extra);
    }

    // ------------------------------------------------------------------
    // Modo 2: bateria de testes que gera os CSVs
    // ------------------------------------------------------------------
    static void bateriaDeTestes(boolean rapido) throws Exception {
        List<String> arquivos = new ArrayList<>(List.of(AMOSTRAS));
        if (!rapido) {
            for (int copias : COPIAS) {
                arquivos.add(gerarTextoCombinado(copias));
            }
        }
        String[] palavras = rapido ? new String[] {"the"} : PALAVRAS;
        int repeticoes = rapido ? 3 : REPETICOES;
        List<Integer> threads = listaDeThreads();

        boolean gpu = ParallelGPU.inicializar();
        System.out.println("CPU: " + NUCLEOS + " núcleos lógicos | threads testadas: " + threads);
        System.out.println("GPU: " + (gpu ? ParallelGPU.getNomeDispositivo()
                : "indisponível, a versão GPU será pulada (" + ParallelGPU.getErroInicializacao() + ")"));
        System.out.println("Repetições por configuração: " + repeticoes + " (+" + AQUECIMENTO + " de aquecimento)");

        // aquecimento geral: deixa a JIT do Java compilar os laços antes da primeira medição
        char[] aquecimento = Texto.lerArquivo(AMOSTRAS[0]);
        for (int i = 0; i < 10; i++) {
            SerialCPU.contar(aquecimento, "the");
            ParallelCPU.contar(aquecimento, "the", NUCLEOS);
            if (gpu) {
                ParallelGPU.contar(aquecimento, "the");
            }
        }

        Files.createDirectories(Paths.get("resultados"));
        List<Medicao> medicoes = new ArrayList<>();
        try (PrintWriter csv = new PrintWriter(Files.newBufferedWriter(Paths.get("resultados", "resultados.csv"),
                StandardCharsets.UTF_8))) {
            csv.println("arquivo,tamanho_mb,caracteres,palavra,metodo,threads,repeticao,ocorrencias,"
                    + "tempo_ms,transferencia_ms,kernel_ms");

            for (String arquivo : arquivos) {
                char[] texto = Texto.lerArquivo(arquivo);
                String nome = new File(arquivo).getName().replace(".txt", "");
                double mb = Files.size(Paths.get(arquivo)) / (1024.0 * 1024.0);

                for (String palavra : palavras) {
                    int esperado = SerialCPU.contar(texto, palavra);
                    System.out.printf("%n== %s (%.2f MB) | palavra \"%s\" ==%n", nome, mb, palavra);

                    List<Medicao> novas = new ArrayList<>();
                    novas.addAll(medir("SerialCPU", 1, repeticoes, esperado,
                            () -> SerialCPU.contar(texto, palavra)));
                    for (int t : threads) {
                        novas.addAll(medir("ParallelCPU", t, repeticoes, esperado,
                                () -> ParallelCPU.contar(texto, palavra, t)));
                    }
                    if (gpu) {
                        novas.addAll(medir("ParallelGPU", 0, repeticoes, esperado,
                                () -> ParallelGPU.contar(texto, palavra)));
                    }
                    for (Medicao m : novas) {
                        m.arquivo = nome;
                        m.palavra = palavra;
                        m.tamanhoMb = mb;
                        m.caracteres = texto.length;
                        csv.println(String.format(Locale.US, "%s,%.3f,%d,%s,%s,%d,%d,%d,%.4f,%s,%s",
                                m.arquivo, m.tamanhoMb, m.caracteres, m.palavra, m.metodo, m.threads, m.repeticao,
                                m.ocorrencias, m.tempoMs,
                                m.metodo.equals("ParallelGPU") ? String.format(Locale.US, "%.4f", m.transferenciaMs) : "",
                                m.metodo.equals("ParallelGPU") ? String.format(Locale.US, "%.4f", m.kernelMs) : ""));
                    }
                    csv.flush();
                    medicoes.addAll(novas);
                }
            }
        }
        gravarResumo(medicoes);
        gravarAmbiente(threads, repeticoes);
        System.out.println("\nCSV gravados em resultados/resultados.csv, resultados/resumo.csv e resultados/ambiente.txt");
    }

    /** Executa uma configuração: aquecimento + 'repeticoes' execuções medidas. */
    static List<Medicao> medir(String metodo, int threads, int repeticoes, int esperado, Contagem contagem)
            throws Exception {
        for (int i = 0; i < AQUECIMENTO; i++) {
            contagem.executar();
        }
        List<Medicao> lista = new ArrayList<>();
        double soma = 0;
        for (int r = 1; r <= repeticoes; r++) {
            long inicio = System.nanoTime();
            int ocorrencias = contagem.executar();
            double ms = (System.nanoTime() - inicio) / 1e6;

            if (ocorrencias != esperado) {
                throw new IllegalStateException(metodo + " contou " + ocorrencias + " mas o serial contou " + esperado);
            }
            Medicao m = new Medicao();
            m.metodo = metodo;
            m.threads = threads;
            m.repeticao = r;
            m.ocorrencias = ocorrencias;
            m.tempoMs = ms;
            if (metodo.equals("ParallelGPU")) {
                m.transferenciaMs = ParallelGPU.ultimaTransferenciaMs;
                m.kernelMs = ParallelGPU.ultimoKernelMs;
            }
            lista.add(m);
            soma += ms;
        }
        String config = metodo.equals("ParallelCPU") ? " (" + threads + " threads)" : "";
        System.out.printf("%-12s: %d ocorrências em %8.3f ms (média de %d)%s%n",
                metodo, esperado, soma / repeticoes, repeticoes, config);
        return lista;
    }

    /** 1, 2, 4, 8... até o número de núcleos lógicos da máquina (que sempre entra na lista). */
    static List<Integer> listaDeThreads() {
        List<Integer> lista = new ArrayList<>();
        for (int t = 1; t < NUCLEOS; t *= 2) {
            lista.add(t);
        }
        lista.add(NUCLEOS);
        return lista;
    }

    /** Cria amostras/geradas/Combinado_xN.txt = as 3 amostras concatenadas N vezes. */
    static String gerarTextoCombinado(int copias) throws IOException {
        Path destino = Paths.get("amostras", "geradas", "Combinado_x" + copias + ".txt");
        if (!Files.exists(destino)) {
            Files.createDirectories(destino.getParent());
            try (OutputStream saida = Files.newOutputStream(destino)) {
                for (int c = 0; c < copias; c++) {
                    for (String amostra : AMOSTRAS) {
                        saida.write(Files.readAllBytes(Paths.get(amostra)));
                        saida.write('\n');
                    }
                }
            }
        }
        return destino.toString();
    }

    // ------------------------------------------------------------------
    // Estatística: média, desvio padrão, mínimo, máximo, speedup e eficiência
    // ------------------------------------------------------------------
    static void gravarResumo(List<Medicao> medicoes) throws IOException {
        Map<String, List<Medicao>> grupos = new LinkedHashMap<>();
        for (Medicao m : medicoes) {
            grupos.computeIfAbsent(m.arquivo + "|" + m.palavra + "|" + m.metodo + "|" + m.threads,
                    k -> new ArrayList<>()).add(m);
        }
        Map<String, Double> mediaSerial = new LinkedHashMap<>();
        for (List<Medicao> g : grupos.values()) {
            if (g.get(0).metodo.equals("SerialCPU")) {
                mediaSerial.put(g.get(0).arquivo + "|" + g.get(0).palavra, media(g));
            }
        }
        try (PrintWriter csv = new PrintWriter(Files.newBufferedWriter(Paths.get("resultados", "resumo.csv"),
                StandardCharsets.UTF_8))) {
            csv.println("arquivo,tamanho_mb,palavra,metodo,threads,ocorrencias,amostras,media_ms,desvio_ms,"
                    + "min_ms,max_ms,cv_percent,speedup,eficiencia");
            for (List<Medicao> g : grupos.values()) {
                Medicao m = g.get(0);
                double media = media(g);
                double desvio = desvio(g, media);
                double min = Double.MAX_VALUE, max = 0;
                for (Medicao x : g) {
                    min = Math.min(min, x.tempoMs);
                    max = Math.max(max, x.tempoMs);
                }
                double speedup = mediaSerial.get(m.arquivo + "|" + m.palavra) / media;
                String eficiencia = m.metodo.equals("ParallelCPU")
                        ? String.format(Locale.US, "%.4f", speedup / m.threads) : "";
                csv.println(String.format(Locale.US, "%s,%.3f,%s,%s,%d,%d,%d,%.4f,%.4f,%.4f,%.4f,%.2f,%.4f,%s",
                        m.arquivo, m.tamanhoMb, m.palavra, m.metodo, m.threads, m.ocorrencias, g.size(),
                        media, desvio, min, max, 100 * desvio / media, speedup, eficiencia));
            }
        }
    }

    static double media(List<Medicao> g) {
        double soma = 0;
        for (Medicao m : g) {
            soma += m.tempoMs;
        }
        return soma / g.size();
    }

    /** Desvio padrão amostral (n - 1). */
    static double desvio(List<Medicao> g, double media) {
        if (g.size() < 2) {
            return 0;
        }
        double soma = 0;
        for (Medicao m : g) {
            soma += (m.tempoMs - media) * (m.tempoMs - media);
        }
        return Math.sqrt(soma / (g.size() - 1));
    }

    static void gravarAmbiente(List<Integer> threads, int repeticoes) throws IOException {
        List<String> linhas = new ArrayList<>();
        linhas.add("data=" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        linhas.add("sistema=" + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " (" + System.getProperty("os.arch") + ")");
        linhas.add("java=" + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
        linhas.add("nucleos_logicos=" + NUCLEOS);
        linhas.add("threads_testadas=" + threads);
        linhas.add("gpu=" + ParallelGPU.getNomeDispositivo());
        linhas.add("repeticoes=" + repeticoes);
        linhas.add("aquecimento=" + AQUECIMENTO);
        Files.write(Paths.get("resultados", "ambiente.txt"), linhas, StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------
    static void chamarPython() {
        for (String python : new String[] {"python", "python3", "py"}) {
            try {
                Process p = new ProcessBuilder(python, "graficos.py").inheritIO().start();
                if (p.waitFor() == 0) {
                    return;
                }
            } catch (IOException naoEncontrado) {
                // tenta o próximo nome do executável
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        System.out.println("Não consegui gerar os gráficos automaticamente. Rode: pip install pandas matplotlib"
                + " e depois: python graficos.py");
    }

    static boolean temArgumento(String[] args, String nome) {
        for (String a : args) {
            if (a.equalsIgnoreCase(nome)) {
                return true;
            }
        }
        return false;
    }
}

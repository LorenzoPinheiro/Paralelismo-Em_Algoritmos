import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Versão PARALELA na CPU: um pool de threads (ExecutorService) divide o texto em
 * blocos do mesmo tamanho; cada thread conta as ocorrências do seu bloco com o mesmo
 * laço da versão serial e no final as contagens parciais são somadas.
 */
public final class ParallelCPU {

    private ParallelCPU() {
    }

    /** Entrada: arquivo .txt, palavra e número de threads. Saída: número de ocorrências. */
    public static int contar(String arquivo, String palavra, int numThreads)
            throws IOException, InterruptedException, ExecutionException {
        return contar(Texto.lerArquivo(arquivo), palavra, numThreads);
    }

    /** Conta no texto já carregado (é esta chamada que tem o tempo medido). */
    public static int contar(char[] texto, String palavra, int numThreads)
            throws InterruptedException, ExecutionException {
        char[] p = Texto.prepararPalavra(palavra);
        int n = texto.length;
        int tamanhoBloco = (n + numThreads - 1) / numThreads;

        ExecutorService pool = Executors.newFixedThreadPool(numThreads);
        try {
            List<Future<Integer>> parciais = new ArrayList<>();
            for (int t = 0; t < numThreads; t++) {
                int inicio = (int) Math.min(n, (long) t * tamanhoBloco);
                int fim = (int) Math.min(n, (long) inicio + tamanhoBloco);
                // cada tarefa conta as palavras que começam dentro do seu bloco
                parciais.add(pool.submit(() -> SerialCPU.contarIntervalo(texto, inicio, fim, p)));
            }
            int total = 0;
            for (Future<Integer> parcial : parciais) {
                total += parcial.get(); // espera cada thread terminar e soma (redução)
            }
            return total;
        } finally {
            pool.shutdown();
        }
    }
}

import java.io.IOException;

/**
 * Versão SERIAL na CPU: um único laço percorre o texto palavra por palavra
 * e conta quantas são iguais à palavra buscada.
 */
public final class SerialCPU {

    private SerialCPU() {
    }

    /** Entrada: arquivo .txt e palavra. Saída: número de ocorrências. */
    public static int contar(String arquivo, String palavra) throws IOException {
        return contar(Texto.lerArquivo(arquivo), palavra);
    }

    /** Conta no texto já carregado (é esta chamada que tem o tempo medido). */
    public static int contar(char[] texto, String palavra) {
        return contarIntervalo(texto, 0, texto.length, Texto.prepararPalavra(palavra));
    }

    /**
     * Conta as palavras iguais a 'palavra' que COMEÇAM no intervalo [inicio, fim).
     * Uma palavra que começa dentro do intervalo pode terminar depois de 'fim'; por isso
     * o ParallelCPU pode cortar o texto em qualquer posição sem contar nada duas vezes.
     */
    public static int contarIntervalo(char[] texto, int inicio, int fim, char[] palavra) {
        int total = 0;
        int i = inicio;
        while (i < fim) {
            boolean comecaPalavra = Texto.ehLetra(texto[i]) && (i == 0 || !Texto.ehLetra(texto[i - 1]));
            if (!comecaPalavra) {
                i++;
                continue;
            }
            int j = i; // procura o fim da palavra atual
            while (j < texto.length && Texto.ehLetra(texto[j])) {
                j++;
            }
            if (j - i == palavra.length && mesmaPalavra(texto, i, palavra)) {
                total++;
            }
            i = j; // pula para depois da palavra
        }
        return total;
    }

    private static boolean mesmaPalavra(char[] texto, int pos, char[] palavra) {
        for (int k = 0; k < palavra.length; k++) {
            if (texto[pos + k] != palavra[k]) {
                return false;
            }
        }
        return true;
    }
}

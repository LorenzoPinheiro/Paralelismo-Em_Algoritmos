import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * Funções comuns aos três métodos (SerialCPU, ParallelCPU e ParallelGPU).
 *
 * Regra de "palavra" usada nas 3 versões (assim as contagens sempre batem):
 *  - o texto e a palavra buscada são convertidos para minúsculas (a busca ignora maiúsculas);
 *  - palavra = sequência de letras (a-z e letras acentuadas) e dígitos;
 *  - qualquer outro caractere (espaço, pontuação, apóstrofo, hífen...) separa palavras.
 *  Ex.: buscando "the", contam "The" e "THE", mas não "theme" nem "other".
 */
public final class Texto {

    private Texto() {
    }

    /** Lê um arquivo .txt (UTF-8) e devolve o texto em minúsculas como vetor de char. */
    public static char[] lerArquivo(String caminho) throws IOException {
        byte[] bytes = Files.readAllBytes(Paths.get(caminho));
        return new String(bytes, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT).toCharArray();
    }

    /** true se o caractere faz parte de uma palavra (mesma regra usada no kernel OpenCL). */
    public static boolean ehLetra(char c) {
        return (c >= 'a' && c <= 'z')
                || (c >= '0' && c <= '9')
                || (c >= 0xC0 && c <= 0x24F && c != 0xD7 && c != 0xF7); // letras acentuadas (à, é, ñ, ç...)
    }

    /** Valida a palavra buscada e a devolve em minúsculas. */
    public static char[] prepararPalavra(String palavra) {
        char[] p = palavra.trim().toLowerCase(Locale.ROOT).toCharArray();
        if (p.length == 0) {
            throw new IllegalArgumentException("A palavra buscada não pode ser vazia.");
        }
        for (char c : p) {
            if (!ehLetra(c)) {
                throw new IllegalArgumentException("A palavra \"" + palavra + "\" deve ter apenas letras e números.");
            }
        }
        return p;
    }
}

# Análise comparativa de algoritmos com uso de paralelismo

**Contagem de ocorrências de uma palavra em textos: SerialCPU x ParallelCPU x ParallelGPU (Java + OpenCL)**

Disciplina: Computação Paralela e Concorrente — UNIFOR

| Integrante | Matrícula |
| --- | --- |
| Lorenzo Barros | 2410428 |
| Diogo Gifoni | 2410398 |

Repositório no GitHub: **https://github.com/LorenzoPinheiro/Paralelismo-Em_Algoritmos**

---

## Resumo

Este trabalho compara o desempenho de três implementações em Java de um algoritmo que conta quantas vezes uma palavra aparece em um arquivo de texto: **SerialCPU** (um laço simples em uma thread), **ParallelCPU** (pool de threads que divide o texto em blocos) e **ParallelGPU** (kernel OpenCL executado na placa de vídeo pela biblioteca JOCL). Os testes usaram as três amostras fornecidas (Drácula, Moby Dick e Dom Quixote, de 0,85 MB a 2,1 MB) e três textos maiores gerados a partir delas (até 83,8 MB), com três palavras de natureza diferente e 1, 2, 4, 8 e 16 threads. Cada configuração foi executada 5 vezes (mais 2 execuções de aquecimento) e os tempos foram gravados em CSV e analisados com média, desvio padrão, coeficiente de variação, speedup e eficiência. Os três métodos produziram sempre a mesma contagem. Em textos pequenos (até ~2 MB) o custo de criar threads domina e a GPU foi a mais rápida (até 3,2x sobre o serial). No maior texto, a ParallelCPU com 16 threads chegou a **10,2x** de speedup, enquanto a GPU ficou em ~5x, limitada pelo tempo de enviar o texto para a memória da GPU (50% a 62% do seu tempo total).

## 1. Introdução

Contar ocorrências de uma palavra é um problema simples, mas que exige percorrer todo o texto, por isso o tempo cresce linearmente com o tamanho da entrada. Como cada trecho do texto pode ser analisado de forma independente, o problema é **naturalmente paralelizável** (paralelismo de dados), e serve bem para comparar CPU com uma thread, CPU com várias threads e GPU.

Métodos implementados:

| Método | Arquivo | Ideia |
| --- | --- | --- |
| **SerialCPU** | `src/SerialCPU.java` | Um laço percorre o texto caractere a caractere; ao encontrar o início de uma palavra, acha o fim dela e compara com a palavra buscada. |
| **ParallelCPU** | `src/ParallelCPU.java` | Um `ExecutorService` (pool fixo de *N* threads) divide o texto em *N* blocos iguais. Cada thread roda o mesmo laço do serial no seu bloco e devolve uma contagem parcial (`Future<Integer>`); no final as parciais são somadas (redução). |
| **ParallelGPU** | `src/ParallelGPU.java` | O texto é copiado para a memória da GPU e um kernel OpenCL é lançado com **um work-item por caractere**. Cada work-item verifica se a palavra começa naquela posição; se sim, faz `atomic_inc` em um contador global. |

Regra de palavra (igual nos três métodos, em `src/Texto.java`): o texto é convertido para minúsculas, e uma palavra é uma sequência de letras (a–z e letras acentuadas) e dígitos. Assim, buscando `the`, contam `The` e `THE`, mas não `theme` nem `other`. Por usarem exatamente a mesma regra, os três métodos sempre retornam o mesmo número, e o programa confere isso a cada execução.

**Cuidado com a divisão do texto (ParallelCPU):** cortar o texto em blocos pode partir uma palavra no meio. Para não contar nada duas vezes, cada thread conta apenas as palavras que **começam** dentro do seu bloco, mesmo que terminem no bloco seguinte.

## 2. Como executar

### Requisitos

- **JDK 11 ou superior** (testado com Java 21).
- **Biblioteca JOCL 2.0.4** — já está incluída no projeto em **`lib/jocl-2.0.4.jar`**. Não é preciso instalar nada: o `.jar` já traz a DLL/SO nativa para Windows, Linux e macOS. Basta que o arquivo continue na pasta `lib/` e que seja passado no `-cp` (os scripts já fazem isso).
- Driver de vídeo com suporte a **OpenCL** (os drivers atuais da NVIDIA, AMD e Intel já trazem). Se a máquina não tiver OpenCL, o programa **não trava**: avisa e executa só as versões de CPU.
- Para os gráficos: **Python 3** com `pip install pandas matplotlib`.

### Estrutura

```
contagem-palavras-paralela/
├── src/                 código Java (Main, SerialCPU, ParallelCPU, ParallelGPU, Texto)
├── lib/jocl-2.0.4.jar   biblioteca JOCL (OpenCL para Java)  <-- a biblioteca fica aqui
├── amostras/            textos de entrada (.txt); amostras/geradas/ é criada ao rodar
├── resultados/          CSV gerados (resultados.csv, resumo.csv, ambiente.txt)
├── graficos/            gráficos PNG gerados pelo graficos.py (+ 0_todos_os_graficos.png)
├── graficos.py          gera os gráficos com matplotlib
├── executar.bat         compila e executa no Windows
└── executar.sh          compila e executa no Linux/macOS
```

### Opção 1 — scripts prontos

Windows: dar dois cliques em `executar.bat` (ou rodar no terminal). 

```powershell
./executar.bat
```
Linux/macOS: `sh executar.sh`.

### Opção 2 — comandos manuais (na pasta do projeto)

Windows (PowerShell ou cmd):

```
javac -encoding UTF-8 -cp lib\jocl-2.0.4.jar -d out src\*.java
java -Xmx2g -cp "out;lib\jocl-2.0.4.jar" Main
```

Linux/macOS (o separador do classpath é `:`):

```
javac -encoding UTF-8 -cp lib/jocl-2.0.4.jar -d out src/*.java
java -Xmx2g -cp "out:lib/jocl-2.0.4.jar" Main
```

### Modos do programa

| Comando | O que faz |
| --- | --- |
| `java ... Main amostras/Dracula-165307.txt vampire` | Conta a palavra no arquivo com os 3 métodos e mostra a saída pedida no enunciado. |
| `java ... Main` | Bateria completa (~1 min): gera os textos maiores, roda todos os testes, grava os CSV e chama o `graficos.py`, que abre a janela com todos os gráficos (feche a janela para terminar). |
| `java ... Main rapido` | Bateria curta (só as 3 amostras e a palavra "the"), para conferir se está tudo funcionando. |
| `java ... Main semgraficos` | Bateria completa sem chamar o Python. |
| `python graficos.py` | Refaz os gráficos a partir dos CSV, sem rodar os testes de novo, e abre a janela com todos eles. |
| `python graficos.py --sem-janela` | Só salva os PNG, sem abrir a janela. |

Exemplo de saída (modo de um arquivo):

```
Arquivo: amostras/Dracula-165307.txt | palavra: "vampire" | 16 núcleos lógicos
(tempo = média de 5 execuções, depois de 5 de aquecimento)

SerialCPU: 28 ocorrências em 3,24 ms
ParallelCPU: 28 ocorrências em 6,37 ms (16 threads)
ParallelGPU: 28 ocorrências em 1,65 ms (gfx902)
```

## 3. Metodologia

### 3.1 Implementação e framework de teste

O `Main.java` funciona como framework de teste: para cada texto e palavra, executa o SerialCPU, o ParallelCPU com 1, 2, 4, 8 e 16 threads (potências de 2 até o número de núcleos lógicos da máquina) e o ParallelGPU. Cada configuração tem **2 execuções de aquecimento** (descartadas, para a JIT do Java compilar o código e o driver da GPU "acordar") e **5 execuções medidas** com `System.nanoTime()`. Toda contagem é comparada com a do serial; se alguma for diferente o programa para com erro.

- O tempo medido é **só o da contagem**: a leitura do arquivo do disco é feita uma vez antes e fica fora da medição, para não misturar velocidade do disco com velocidade de processamento.
- No ParallelCPU o tempo **inclui** criar e encerrar o pool de threads.
- No ParallelGPU o tempo **inclui** criar os buffers, copiar o texto para a GPU, executar o kernel e ler o resultado. A inicialização do OpenCL (escolher dispositivo e compilar o kernel) é feita uma vez só e não entra no tempo. O tempo de transferência e o do kernel também são gravados separadamente.

### 3.2 Conjuntos de dados

Para variar o **tamanho** e a **natureza** da entrada foram usados textos em inglês e espanhol, de 0,85 MB a 83,8 MB, e três palavras com frequências bem diferentes:

| Texto | Tamanho | Idioma | "the" | "que" | "vampire" |
| --- | ---: | --- | ---: | ---: | ---: |
| Drácula (amostra) | 0,85 MB | inglês | 8.104 | 0 | 28 |
| Moby Dick (amostra) | 1,22 MB | inglês | 14.727 | 0 | 0 |
| Dom Quixote (amostra) | 2,12 MB | espanhol | 188 | 20.769 | 0 |
| Combinado ×2 | 8,38 MB | misto | 46.038 | 41.538 | 56 |
| Combinado ×5 | 20,95 MB | misto | 115.095 | 103.845 | 140 |
| Combinado ×20 | 83,78 MB | misto | 460.380 | 415.380 | 560 |

Os textos "Combinado ×N" são as três amostras concatenadas N vezes; são criados automaticamente em `amostras/geradas/` na primeira execução (por isso não vão no repositório). Os valores da tabela são as contagens obtidas — **idênticas nos três métodos** em todas as 630 execuções medidas.

### 3.3 Ambiente de execução

| Item | Valor |
| --- | --- |
| CPU | AMD Ryzen 7 5700U — 8 núcleos físicos / 16 threads (SMT) |
| GPU | AMD Radeon Graphics integrada (Vega 8, OpenCL `gfx902`), memória compartilhada com a CPU |
| RAM | 16 GB |
| Sistema | Windows 11 (64 bits) |
| Java | OpenJDK 21 (Eclipse Temurin), JOCL 2.0.4 |
| Gráficos | Python 3.12, pandas e matplotlib |

### 3.4 Análise estatística

Para cada combinação (texto, palavra, método, threads) o `Main` grava no `resultados/resumo.csv`:

- **Média** e **desvio padrão amostral** (n − 1) dos 5 tempos, mínimo e máximo;
- **Coeficiente de variação** CV = desvio / média, que mostra se as medições são estáveis;
- **Speedup** S = T<sub>serial</sub> / T<sub>paralelo</sub>;
- **Eficiência** E = S / p (só para a CPU, com *p* = número de threads);
- **Fração serial estimada** (métrica de Karp-Flatt, derivada da Lei de Amdahl): e = (1/S − 1/p) / (1 − 1/p).

Arquivos gerados: `resultados/resultados.csv` (todas as execuções, uma por linha), `resultados/resumo.csv` (estatísticas) e `resultados/ambiente.txt` (máquina usada). Os gráficos são feitos pelo `graficos.py` (pandas + matplotlib), que salva cada um em `graficos/`, junta todos em uma imagem só (`graficos/0_todos_os_graficos.png`) e a abre em uma janela com barra de rolagem (Tkinter) para ver todos os resultados de uma vez; quando o gráfico mostra "média das palavras", é a média dos tempos das 3 palavras.

## 4. Resultados e Discussão

### 4.1 Visão geral

Tempo médio (média das 3 palavras) e speedup em relação ao serial:

| Texto | Tamanho | SerialCPU | ParallelCPU (16 threads) | ParallelGPU | Speedup CPU | Speedup GPU |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Drácula | 0,85 MB | 4,90 ms | 4,65 ms | **2,09 ms** | 1,06x | **2,35x** |
| Moby Dick | 1,22 MB | 6,96 ms | 4,56 ms | **3,05 ms** | 1,53x | **2,30x** |
| Dom Quixote | 2,12 MB | 13,16 ms | 5,78 ms | **4,06 ms** | 2,29x | **3,25x** |
| Combinado ×2 | 8,38 MB | 42,38 ms | 8,49 ms | **8,16 ms** | 5,00x | **5,20x** |
| Combinado ×5 | 20,95 MB | 103,09 ms | **15,17 ms** | 16,82 ms | **6,84x** | 6,15x |
| Combinado ×20 | 83,78 MB | 384,73 ms | **37,78 ms** | 75,70 ms | **10,19x** | 5,09x |

![Tempo x tamanho](graficos/1_tempo_vs_tamanho.png)

O tempo do **SerialCPU** cresce de forma praticamente linear com o tamanho do texto (≈ 4,6 a 6 ms por MB), como esperado para um algoritmo O(n). As versões paralelas crescem mais devagar nos textos pequenos porque, nesses casos, o tempo é dominado por **custos fixos** (criar 16 threads, ou criar buffers e chamar o driver da GPU) e não pelo processamento em si. As curvas da CPU paralela e da GPU se cruzam por volta de 8–20 MB: abaixo disso a GPU vence; acima, a CPU com 16 threads vence.

![Tempo de cada configuração](graficos/2_tempo_por_texto.png)

### 4.2 Efeito do número de threads (ParallelCPU)

Speedup (e eficiência) da ParallelCPU, média das 3 palavras:

| Texto | 1 thread | 2 threads | 4 threads | 8 threads | 16 threads |
| --- | ---: | ---: | ---: | ---: | ---: |
| Drácula (0,85 MB) | 0,82x (82%) | 1,29x (65%) | **1,76x** (44%) | 1,53x (19%) | 1,06x (7%) |
| Moby Dick (1,22 MB) | 0,84x (84%) | 1,34x (67%) | 1,90x (47%) | **2,00x** (25%) | 1,53x (10%) |
| Dom Quixote (2,12 MB) | 0,92x (92%) | 1,55x (77%) | 2,42x (60%) | **2,57x** (32%) | 2,29x (14%) |
| Combinado ×2 (8,4 MB) | 0,96x (96%) | 1,83x (91%) | 3,16x (79%) | **5,35x** (67%) | 5,00x (31%) |
| Combinado ×5 (20,9 MB) | 1,00x (100%) | 1,91x (95%) | 3,64x (91%) | 6,38x (80%) | **6,84x** (43%) |
| Combinado ×20 (83,8 MB) | 1,00x (100%) | 1,84x (92%) | 3,55x (89%) | 6,82x (85%) | **10,19x** (64%) |

![Speedup e eficiência](graficos/3_speedup_eficiencia_threads.png)

Padrões observados:

- **Com 1 thread a versão paralela é mais lenta que a serial** nos textos pequenos (0,82x no Drácula): é o mesmo trabalho, mais o custo de criar o pool e trocar mensagens entre threads. Esse *overhead* desaparece nos textos grandes (1,00x).
- **O número ideal de threads depende do tamanho da entrada.** No Drácula o melhor foi 4 threads; com 16 o ganho praticamente some (1,06x), pois cada thread recebe só ~55 mil caracteres (≈ 0,3 ms de trabalho) e o custo de criar e coordenar as threads passa a dominar.
- **Até 8 threads o ganho é quase linear nos textos grandes** (85% de eficiência no Combinado ×20), pois a CPU tem 8 núcleos físicos. **De 8 para 16 threads** o ganho é menor (6,8x → 10,2x, eficiência 64%), porque as threads 9 a 16 são *SMT* (hyper-threading): dividem o mesmo núcleo físico com outra thread.
- Pela métrica de Karp-Flatt, no maior texto a fração serial estimada é **e ≈ 0,038** (≈ 4% do trabalho não se beneficia do paralelismo: criação das threads, soma final e disputa pela memória). Pela Lei de Amdahl, isso limitaria o speedup a cerca de 26x mesmo com infinitas threads.

### 4.3 CPU paralela x GPU

![Speedup CPU x GPU](graficos/4_speedup_cpu_vs_gpu.png)

A GPU foi a mais rápida nos três textos de amostra e no Combinado ×2, com speedup de 2,3x a 5,2x. Nos textos maiores ela estabiliza em torno de 5–6x, enquanto a CPU com 16 threads continua subindo. O gráfico abaixo explica o motivo:

![Divisão do tempo da GPU](graficos/5_gpu_transferencia_kernel.png)

Entre **50% e 62% do tempo da ParallelGPU é gasto só enviando o texto para a memória da GPU**; o kernel em si é apenas 31–39%. No maior texto são ~172 MB (cada `char` do Java ocupa 2 bytes) transferidos em ~44 ms, e o kernel leva ~30 ms. Como a transferência cresce na mesma proporção que o texto, a GPU não consegue "se afastar" da CPU. Além disso, a GPU usada é **integrada** (Vega 8, com memória compartilhada e banda limitada), e o algoritmo faz pouquíssima conta por byte lido (apenas comparações), ou seja, é limitado por memória, não por processamento — o cenário em que a GPU tem menos vantagem. Em uma GPU dedicada, ou se o texto fosse enviado uma vez e reutilizado em várias buscas, o resultado da GPU tende a ser bem melhor.

Ainda assim, nos textos pequenos a GPU venceu: no Drácula ela levou ~2 ms no total (1 ms de transferência + 0,8 ms de kernel), enquanto a CPU com 16 threads levou ~4,6 ms, quase todo gasto criando e sincronizando as threads.

### 4.4 Natureza da entrada (palavra buscada e idioma)

![Influência da palavra](graficos/6_influencia_da_palavra.png)

A palavra buscada quase não muda o tempo: no maior texto, "the" (460 mil ocorrências), "que" (415 mil) e "vampire" (560) ficaram dentro de ~10% uma da outra nos três métodos. Isso acontece porque o custo principal é **percorrer todo o texto**, e não registrar as ocorrências. Mesmo na GPU, onde cada ocorrência faz um `atomic_inc` no mesmo contador, 460 mil operações atômicas diluídas entre 86 milhões de work-items não causam disputa relevante. O idioma também não teve efeito visível: o Dom Quixote (espanhol, com acentos) teve o mesmo tempo por MB que os textos em inglês. O que realmente determina o desempenho é o **tamanho** do texto.

### 4.5 Variabilidade das medições

![Dispersão das amostras](graficos/7_dispersao_amostras.png)

O coeficiente de variação médio foi de 7% (serial), 9% (CPU paralela) e 9% (GPU). Os maiores CVs (de 20% a 46%) aparecem nos três textos de amostra, principalmente com 8 e 16 threads, em que os tempos são de poucos milissegundos e qualquer interferência do sistema operacional (agendamento das threads, coleta de lixo do Java, variação de frequência da CPU do notebook) pesa bastante. Por isso cada configuração foi repetida e os resultados são apresentados como média ± desvio padrão; ao rodar de novo, os tempos absolutos mudam um pouco, mas os padrões se mantêm. No maior texto as medições são estáveis (CV médio de 3,7%), então as diferenças entre os métodos são bem maiores que o ruído e as conclusões são confiáveis.

## 5. Conclusão

- Os três métodos foram implementados com a mesma regra de palavra e **sempre produziram a mesma contagem**, o que valida as versões paralelas.
- **Paralelismo só compensa quando há trabalho suficiente.** Em textos de ~1 MB, a ParallelCPU com muitas threads quase não ganha do serial por causa do custo de criar e coordenar as threads; em 84 MB ela chegou a **10,2x** com 16 threads.
- **Mais threads nem sempre é melhor**: o número ideal cresce com o tamanho da entrada, e acima do número de núcleos físicos (8) o ganho vem do SMT e é menor.
- **A GPU é vantajosa em entradas pequenas e médias** (até ~8 MB nesta máquina), mas para contagem de palavras — um problema com pouco cálculo por byte — o custo de **transferir os dados** limita o seu ganho a ~5–6x. A GPU compensa mais quando o dado já está na memória dela ou quando há muito processamento por dado.
- O tipo da palavra e o idioma praticamente não influenciam o tempo; o fator dominante é o volume de dados.

Em resumo: para volumes pequenos a GPU (ou mesmo o serial) é suficiente; para volumes grandes de texto, a CPU multinúcleo com um pool de threads foi a melhor opção neste hardware.

## 6. Referências

- ORACLE. *Java Platform SE 21 — java.util.concurrent (ExecutorService, Executors, Future)*. Disponível em: https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/package-summary.html
- JOCL. *Java bindings for OpenCL*. Disponível em: http://www.jocl.org/
- KHRONOS GROUP. *The OpenCL Specification*. Disponível em: https://registry.khronos.org/OpenCL/
- AMDAHL, G. M. Validity of the single processor approach to achieving large scale computing capabilities. *AFIPS Conference Proceedings*, v. 30, p. 483–485, 1967.
- KARP, A. H.; FLATT, H. P. Measuring parallel processor performance. *Communications of the ACM*, v. 33, n. 5, p. 539–543, 1990.
- PACHECO, P. *An Introduction to Parallel Programming*. Morgan Kaufmann, 2011.
- GOETZ, B. et al. *Java Concurrency in Practice*. Addison-Wesley, 2006.
- PROJECT GUTENBERG. *Dracula*, *Moby Dick* e *Don Quijote* (textos das amostras). Disponível em: https://www.gutenberg.org/
- Matplotlib e pandas — documentação oficial: https://matplotlib.org/ e https://pandas.pydata.org/

## 7. Anexos — Códigos das implementações

Código completo: pasta `src/` do repositório. Trechos principais:

**SerialCPU — laço que percorre as palavras** (`src/SerialCPU.java`)

```java
public static int contarIntervalo(char[] texto, int inicio, int fim, char[] palavra) {
    int total = 0;
    int i = inicio;
    while (i < fim) {
        boolean comecaPalavra = Texto.ehLetra(texto[i]) && (i == 0 || !Texto.ehLetra(texto[i - 1]));
        if (!comecaPalavra) { i++; continue; }
        int j = i;                                   // procura o fim da palavra atual
        while (j < texto.length && Texto.ehLetra(texto[j])) j++;
        if (j - i == palavra.length && mesmaPalavra(texto, i, palavra)) total++;
        i = j;                                       // pula para depois da palavra
    }
    return total;
}
```

**ParallelCPU — pool de threads e redução** (`src/ParallelCPU.java`)

```java
int tamanhoBloco = (n + numThreads - 1) / numThreads;
ExecutorService pool = Executors.newFixedThreadPool(numThreads);
try {
    List<Future<Integer>> parciais = new ArrayList<>();
    for (int t = 0; t < numThreads; t++) {
        int inicio = (int) Math.min(n, (long) t * tamanhoBloco);
        int fim = (int) Math.min(n, (long) inicio + tamanhoBloco);
        parciais.add(pool.submit(() -> SerialCPU.contarIntervalo(texto, inicio, fim, p)));
    }
    int total = 0;
    for (Future<Integer> parcial : parciais) total += parcial.get();
    return total;
} finally {
    pool.shutdown();
}
```

**ParallelGPU — kernel OpenCL** (`src/ParallelGPU.java`)

```c
int ehLetra(ushort c) {
    return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
        || (c >= 0xC0 && c <= 0x24F && c != 0xD7 && c != 0xF7);
}
__kernel void contar(__global const ushort* texto, const int n,
                     __global const ushort* palavra, const int m,
                     __global int* total) {
    int i = get_global_id(0);
    if (i >= n || i + m > n) return;
    if (i > 0 && ehLetra(texto[i - 1])) return;     // nao e inicio de palavra
    for (int k = 0; k < m; k++)
        if (texto[i + k] != palavra[k]) return;     // caractere diferente
    if (i + m < n && ehLetra(texto[i + m])) return; // palavra maior (theme)
    atomic_inc(total);
}
```

**ParallelGPU — chamada do kernel pelo Java (JOCL)**

```java
cl_mem memTexto = clCreateBuffer(contexto, CL_MEM_READ_ONLY, (long) n * Sizeof.cl_ushort, null, null);
// ... buffers da palavra e do contador ...
clEnqueueWriteBuffer(fila, memTexto, CL_TRUE, 0, (long) n * Sizeof.cl_ushort, Pointer.to(texto), 0, null, null);
clSetKernelArg(kernel, 0, Sizeof.cl_mem, Pointer.to(memTexto));
// ... demais argumentos ...
long global = ((n + tamanhoGrupo - 1) / tamanhoGrupo) * tamanhoGrupo;   // 1 work-item por caractere
clEnqueueNDRangeKernel(fila, kernel, 1, null, new long[] {global}, new long[] {tamanhoGrupo}, 0, null, null);
clEnqueueReadBuffer(fila, memTotal, CL_TRUE, 0, Sizeof.cl_int, Pointer.to(total), 0, null, null);
```

| Arquivo | Conteúdo |
| --- | --- |
| `src/Main.java` | Framework de teste: bateria de execuções, verificação das contagens, CSV e estatísticas |
| `src/SerialCPU.java` | Versão serial |
| `src/ParallelCPU.java` | Versão paralela com pool de threads |
| `src/ParallelGPU.java` | Versão OpenCL (JOCL), com o kernel |
| `src/Texto.java` | Leitura do arquivo e regra de palavra (comum aos três) |
| `graficos.py` | Geração dos gráficos (pandas + matplotlib) e janela com todos os gráficos juntos (Tkinter, com rolagem) |

**Link do projeto no GitHub: https://github.com/LorenzoPinheiro/Paralelismo-Em_Algoritmos**

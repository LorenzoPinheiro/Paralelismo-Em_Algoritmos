import static org.jocl.CL.*;

import java.io.IOException;

import org.jocl.CL;
import org.jocl.Pointer;
import org.jocl.Sizeof;
import org.jocl.cl_command_queue;
import org.jocl.cl_context;
import org.jocl.cl_context_properties;
import org.jocl.cl_device_id;
import org.jocl.cl_kernel;
import org.jocl.cl_mem;
import org.jocl.cl_platform_id;
import org.jocl.cl_program;

/**
 * Versão PARALELA na GPU com OpenCL (biblioteca JOCL 2.0.4).
 *
 * Cada work-item da GPU olha UMA posição i do texto e verifica se ali começa a
 * palavra buscada (início de palavra + mesmos caracteres + palavra termina logo depois).
 * Se sim, soma 1 no contador global com atomic_inc. Como há um work-item por
 * caractere, milhões de posições são verificadas ao mesmo tempo.
 */
public final class ParallelGPU {

    /** Código do kernel OpenCL (char do Java = ushort de 16 bits no OpenCL). */
    private static final String KERNEL =
            "int ehLetra(ushort c) {                                                      \n"
          + "    return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')                 \n"
          + "        || (c >= 0xC0 && c <= 0x24F && c != 0xD7 && c != 0xF7);              \n"
          + "}                                                                            \n"
          + "__kernel void contar(__global const ushort* texto, const int n,              \n"
          + "                     __global const ushort* palavra, const int m,            \n"
          + "                     __global int* total) {                                  \n"
          + "    int i = get_global_id(0);                                                \n"
          + "    if (i >= n || i + m > n) return;                                         \n"
          + "    if (i > 0 && ehLetra(texto[i - 1])) return;     // nao e inicio de palavra\n"
          + "    for (int k = 0; k < m; k++)                                              \n"
          + "        if (texto[i + k] != palavra[k]) return;     // caractere diferente   \n"
          + "    if (i + m < n && ehLetra(texto[i + m])) return; // palavra maior (theme) \n"
          + "    atomic_inc(total);                                                       \n"
          + "}                                                                            \n";

    private static cl_context contexto;
    private static cl_command_queue fila;
    private static cl_kernel kernel;
    private static long tamanhoGrupo;
    private static String nomeDispositivo = "indisponível";
    private static String erroInicializacao = null;

    /** Tempos da última chamada (para separar transferência de dados e execução do kernel). */
    public static double ultimaTransferenciaMs;
    public static double ultimoKernelMs;

    private ParallelGPU() {
    }

    /**
     * Prepara o OpenCL uma única vez (escolhe o dispositivo e compila o kernel).
     * Este custo fixo NÃO entra no tempo das contagens. Retorna false se não houver OpenCL.
     */
    public static synchronized boolean inicializar() {
        if (kernel != null) {
            return true;
        }
        if (erroInicializacao != null) {
            return false;
        }
        try {
            CL.setExceptionsEnabled(true);
            int[] qtd = new int[1];
            clGetPlatformIDs(0, null, qtd);
            cl_platform_id[] plataformas = new cl_platform_id[qtd[0]];
            clGetPlatformIDs(plataformas.length, plataformas, null);

            // procura uma GPU em qualquer plataforma; se não houver, aceita qualquer dispositivo OpenCL
            cl_platform_id plataforma = null;
            cl_device_id dispositivo = null;
            for (long tipo : new long[] {CL_DEVICE_TYPE_GPU, CL_DEVICE_TYPE_ALL}) {
                for (cl_platform_id p : plataformas) {
                    try {
                        cl_device_id[] d = new cl_device_id[1];
                        clGetDeviceIDs(p, tipo, 1, d, null);
                        plataforma = p;
                        dispositivo = d[0];
                        break;
                    } catch (Exception semDispositivo) {
                        // esta plataforma não tem dispositivo deste tipo
                    }
                }
                if (dispositivo != null) {
                    break;
                }
            }
            if (dispositivo == null) {
                throw new IllegalStateException("nenhum dispositivo OpenCL encontrado");
            }

            cl_context_properties propriedades = new cl_context_properties();
            propriedades.addProperty(CL_CONTEXT_PLATFORM, plataforma);
            contexto = clCreateContext(propriedades, 1, new cl_device_id[] {dispositivo}, null, null, null);
            fila = criarFila(dispositivo);

            cl_program programa = clCreateProgramWithSource(contexto, 1, new String[] {KERNEL}, null, null);
            clBuildProgram(programa, 0, null, null, null, null);
            kernel = clCreateKernel(programa, "contar", null);

            long[] maxGrupo = new long[1];
            clGetKernelWorkGroupInfo(kernel, dispositivo, CL_KERNEL_WORK_GROUP_SIZE, Sizeof.size_t,
                    Pointer.to(maxGrupo), null);
            tamanhoGrupo = Math.max(1, Math.min(256, maxGrupo[0]));
            nomeDispositivo = textoDoDispositivo(dispositivo, CL_DEVICE_NAME);
            return true;
        } catch (Throwable e) { // inclui UnsatisfiedLinkError quando não há driver OpenCL
            erroInicializacao = e.toString();
            kernel = null;
            return false;
        }
    }

    public static String getNomeDispositivo() {
        return nomeDispositivo;
    }

    public static String getErroInicializacao() {
        return erroInicializacao;
    }

    /** Entrada: arquivo .txt e palavra. Saída: número de ocorrências. */
    public static int contar(String arquivo, String palavra) throws IOException {
        return contar(Texto.lerArquivo(arquivo), palavra);
    }

    /** Conta no texto já carregado (inclui envio dos dados para a GPU, kernel e leitura do resultado). */
    public static int contar(char[] texto, String palavra) {
        if (!inicializar()) {
            throw new IllegalStateException("OpenCL indisponível: " + erroInicializacao);
        }
        char[] p = Texto.prepararPalavra(palavra);
        int n = texto.length;
        int[] total = {0};

        // 1) cria os buffers na memória da GPU e copia texto e palavra para lá
        long t0 = System.nanoTime();
        cl_mem memTexto = clCreateBuffer(contexto, CL_MEM_READ_ONLY, (long) n * Sizeof.cl_ushort, null, null);
        cl_mem memPalavra = clCreateBuffer(contexto, CL_MEM_READ_ONLY | CL_MEM_COPY_HOST_PTR,
                (long) p.length * Sizeof.cl_ushort, Pointer.to(p), null);
        cl_mem memTotal = clCreateBuffer(contexto, CL_MEM_READ_WRITE | CL_MEM_COPY_HOST_PTR,
                Sizeof.cl_int, Pointer.to(total), null);
        clEnqueueWriteBuffer(fila, memTexto, CL_TRUE, 0, (long) n * Sizeof.cl_ushort, Pointer.to(texto), 0, null, null);
        clFinish(fila);
        long t1 = System.nanoTime();

        // 2) executa o kernel: um work-item por caractere (arredondado para múltiplo do grupo)
        clSetKernelArg(kernel, 0, Sizeof.cl_mem, Pointer.to(memTexto));
        clSetKernelArg(kernel, 1, Sizeof.cl_int, Pointer.to(new int[] {n}));
        clSetKernelArg(kernel, 2, Sizeof.cl_mem, Pointer.to(memPalavra));
        clSetKernelArg(kernel, 3, Sizeof.cl_int, Pointer.to(new int[] {p.length}));
        clSetKernelArg(kernel, 4, Sizeof.cl_mem, Pointer.to(memTotal));
        long global = ((n + tamanhoGrupo - 1) / tamanhoGrupo) * tamanhoGrupo;
        clEnqueueNDRangeKernel(fila, kernel, 1, null, new long[] {global}, new long[] {tamanhoGrupo}, 0, null, null);
        clFinish(fila);
        long t2 = System.nanoTime();

        // 3) lê o contador de volta e libera a memória da GPU
        clEnqueueReadBuffer(fila, memTotal, CL_TRUE, 0, Sizeof.cl_int, Pointer.to(total), 0, null, null);
        clReleaseMemObject(memTexto);
        clReleaseMemObject(memPalavra);
        clReleaseMemObject(memTotal);

        ultimaTransferenciaMs = (t1 - t0) / 1e6;
        ultimoKernelMs = (t2 - t1) / 1e6;
        return total[0];
    }

    @SuppressWarnings("deprecation")
    private static cl_command_queue criarFila(cl_device_id dispositivo) {
        return clCreateCommandQueue(contexto, dispositivo, 0, null); // funciona em OpenCL 1.x e 2.x
    }

    private static String textoDoDispositivo(cl_device_id dispositivo, int parametro) {
        long[] tamanho = new long[1];
        clGetDeviceInfo(dispositivo, parametro, 0, null, tamanho);
        byte[] buffer = new byte[(int) tamanho[0]];
        clGetDeviceInfo(dispositivo, parametro, buffer.length, Pointer.to(buffer), null);
        return new String(buffer, 0, Math.max(0, buffer.length - 1)).trim();
    }
}

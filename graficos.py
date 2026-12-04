"""
Gera os gráficos a partir dos CSV gravados pelo Main.java.

    pip install pandas matplotlib
    python graficos.py               -> salva os PNG em graficos/ e abre uma janela com
                                        todos os gráficos juntos (com barra de rolagem)
    python graficos.py --sem-janela  -> só salva os PNG, sem abrir a janela
"""
import os
import re
import sys

import matplotlib

matplotlib.use("Agg")  # os gráficos são desenhados direto em arquivo; a janela é feita no final
import matplotlib.pyplot as plt
import pandas as pd

PASTA = os.path.dirname(os.path.abspath(__file__))
SAIDA = os.path.join(PASTA, "graficos")
os.makedirs(SAIDA, exist_ok=True)

resumo = pd.read_csv(os.path.join(PASTA, "resultados", "resumo.csv"))
brutos = pd.read_csv(os.path.join(PASTA, "resultados", "resultados.csv"))

# ---------------- estilo ----------------
COR = {"SerialCPU": "#2a78d6", "ParallelCPU": "#eb6834", "ParallelGPU": "#1baf7a"}
RAMPA = ["#86b6ef", "#5598e7", "#2a78d6", "#1c5cab", "#104281", "#0d366b"]  # tamanho: claro -> escuro
TINTA, TINTA2, GRADE = "#0b0b0b", "#52514e", "#e4e3df"
plt.rcParams.update({
    "figure.facecolor": "white", "axes.facecolor": "white", "savefig.dpi": 150,
    "font.size": 10, "axes.titlesize": 12, "axes.titleweight": "bold", "axes.titlelocation": "left",
    "axes.edgecolor": TINTA2, "axes.labelcolor": TINTA, "xtick.color": TINTA2, "ytick.color": TINTA2,
    "axes.spines.top": False, "axes.spines.right": False, "axes.grid": True, "grid.color": GRADE,
    "grid.linewidth": 0.8, "axes.axisbelow": True, "legend.frameon": False, "lines.linewidth": 2,
})


def nome_curto(arquivo):
    nomes = {"Dracula": "Drácula", "MobyDick": "Moby Dick", "DonQuixote": "Dom Quixote"}
    base = re.sub(r"-\d+$", "", arquivo)
    base = nomes.get(base, base)
    return base.replace("Combinado_x", "Combinado ×")


def fmt(v):
    return f"{v:,.1f}".replace(",", "X").replace(".", ",").replace("X", ".")


GERADOS = []  # caminhos dos PNG, na ordem, para montar a imagem única no final


def salvar(fig, nome):
    fig.tight_layout()
    caminho = os.path.join(SAIDA, nome)
    fig.savefig(caminho, bbox_inches="tight")
    plt.close(fig)
    GERADOS.append(caminho)
    print("  graficos/" + nome)


# ordem dos arquivos = tamanho crescente
arquivos = resumo.groupby("arquivo")["tamanho_mb"].first().sort_values()
ordem = list(arquivos.index)
rotulo = {a: f"{nome_curto(a)}\n{fmt(arquivos[a])} MB" for a in ordem}
max_threads = int(resumo.loc[resumo.metodo == "ParallelCPU", "threads"].max())
tem_gpu = (resumo.metodo == "ParallelGPU").any()
palavras = list(dict.fromkeys(resumo.palavra))
palavra_base = "the" if "the" in palavras else palavras[0]

# média das palavras para cada arquivo/configuração (a palavra quase não muda o tempo)
geral = (resumo.groupby(["arquivo", "metodo", "threads"], as_index=False)
         .agg(media_ms=("media_ms", "mean"), speedup=("speedup", "mean"), tamanho_mb=("tamanho_mb", "first")))


def serie(metodo, threads=None, base=None):
    tabela = geral if base is None else base
    filtro = tabela.metodo == metodo
    if threads is not None:
        filtro &= tabela.threads == threads
    return tabela[filtro].set_index("arquivo").reindex(ordem)


print("Gerando gráficos:")

# 1) Tempo x tamanho do texto ---------------------------------------------------
fig, ax = plt.subplots(figsize=(8, 5))
linhas = [("SerialCPU", None, "SerialCPU"), ("ParallelCPU", max_threads, f"ParallelCPU ({max_threads} threads)")]
if tem_gpu:
    linhas.append(("ParallelGPU", None, "ParallelGPU"))
for metodo, t, legenda in linhas:
    s = serie(metodo, t)
    ax.plot(s.tamanho_mb, s.media_ms, marker="o", markersize=7, color=COR[metodo], label=legenda)
    ax.annotate(f"{fmt(s.media_ms.iloc[-1])} ms", (s.tamanho_mb.iloc[-1], s.media_ms.iloc[-1]),
                xytext=(8, 0), textcoords="offset points", va="center", color=TINTA, fontsize=9)
ax.set_xscale("log")
ax.set_yscale("log")
ax.set_xlabel("Tamanho do texto (MB, escala log)")
ax.set_ylabel("Tempo médio da contagem (ms, escala log)")
ax.set_title("Tempo de execução x tamanho da entrada")
ax.set_xticks(list(arquivos.values))
ax.set_xticklabels([fmt(v) for v in arquivos.values])
ax.minorticks_off()
ax.legend(loc="upper left")
ax.set_xlim(right=arquivos.max() * 2.2)
salvar(fig, "1_tempo_vs_tamanho.png")

# 2) Todas as configurações em cada texto (barras com desvio padrão) ------------
configs = [("SerialCPU", 1, "Serial")]
configs += [("ParallelCPU", t, f"CPU {t}t") for t in sorted(resumo.loc[resumo.metodo == "ParallelCPU", "threads"].unique())]
if tem_gpu:
    configs.append(("ParallelGPU", 0, "GPU"))
base = resumo[resumo.palavra == palavra_base]
colunas = 3
fig, eixos = plt.subplots(2, colunas, figsize=(13, 7.5))
for ax, arquivo in zip(eixos.flat, ordem):
    dados = [base[(base.arquivo == arquivo) & (base.metodo == m) & (base.threads == t)].iloc[0] for m, t, _ in configs]
    x = range(len(configs))
    ax.bar(x, [d.media_ms for d in dados], yerr=[d.desvio_ms for d in dados], width=0.75,
           color=[COR[m] for m, _, _ in configs], edgecolor="white", linewidth=1.5,
           error_kw={"ecolor": TINTA2, "elinewidth": 1, "capsize": 3})
    ax.set_xticks(list(x))
    ax.set_xticklabels([c[2] for c in configs], rotation=45, ha="right", fontsize=8)
    ax.set_title(rotulo[arquivo].replace("\n", " - "), fontsize=10)
    ax.set_ylabel("ms")
    ax.grid(axis="x", visible=False)
for ax in list(eixos.flat)[len(ordem):]:
    ax.set_visible(False)
fig.suptitle(f'Tempo médio (± desvio padrão) de cada configuração - palavra "{palavra_base}"',
             x=0.01, ha="left", fontweight="bold", fontsize=13)
fig.legend(handles=[plt.Rectangle((0, 0), 1, 1, color=COR[m]) for m in COR if m != "ParallelGPU" or tem_gpu],
           labels=[m for m in COR if m != "ParallelGPU" or tem_gpu], loc="upper right", ncol=3)
salvar(fig, "2_tempo_por_texto.png")

# 3) Speedup e eficiência da ParallelCPU pelo número de threads -----------------
cpu = geral[geral.metodo == "ParallelCPU"].copy()
cpu["eficiencia"] = cpu.speedup / cpu.threads
lista_threads = sorted(cpu.threads.unique())
fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(13, 5))
ax1.plot(lista_threads, lista_threads, "--", color=TINTA2, linewidth=1, label="Ideal (linear)")
for i, arquivo in enumerate(ordem):
    s = cpu[cpu.arquivo == arquivo].sort_values("threads")
    cor = RAMPA[min(i, len(RAMPA) - 1)]
    ax1.plot(s.threads, s.speedup, marker="o", markersize=6, color=cor, label=rotulo[arquivo].replace("\n", " - "))
    ax2.plot(s.threads, s.eficiencia, marker="o", markersize=6, color=cor)
    ax1.annotate(f"{fmt(s.speedup.iloc[-1])}x", (s.threads.iloc[-1], s.speedup.iloc[-1]), xytext=(6, 0),
                 textcoords="offset points", va="center", fontsize=8, color=TINTA)
for ax in (ax1, ax2):
    ax.set_xscale("log", base=2)
    ax.set_xticks(lista_threads)
    ax.set_xticklabels([str(t) for t in lista_threads])
    ax.minorticks_off()
    ax.set_xlabel("Número de threads")
ax1.set_ylabel("Speedup (tempo serial / tempo paralelo)")
ax1.set_title("Speedup da ParallelCPU")
ax1.legend(fontsize=8, loc="upper left")
ax2.axhline(1, color=TINTA2, linestyle="--", linewidth=1)
ax2.set_ylim(0, 1.15)
ax2.set_ylabel("Eficiência (speedup / threads)")
ax2.set_title("Eficiência da ParallelCPU")
salvar(fig, "3_speedup_eficiencia_threads.png")

# 4) Speedup da melhor CPU e da GPU em relação ao serial ------------------------
fig, ax = plt.subplots(figsize=(10, 5))
largura = 0.38 if tem_gpu else 0.6
x = range(len(ordem))
grupos = [("ParallelCPU", max_threads, f"ParallelCPU ({max_threads} threads)")]
if tem_gpu:
    grupos.append(("ParallelGPU", None, "ParallelGPU"))
for j, (metodo, t, legenda) in enumerate(grupos):
    s = serie(metodo, t)
    pos = [i + (j - (len(grupos) - 1) / 2) * largura for i in x]
    barras = ax.bar(pos, s.speedup, width=largura, color=COR[metodo], edgecolor="white", linewidth=1.5, label=legenda)
    ax.bar_label(barras, labels=[f"{fmt(v)}x" for v in s.speedup], padding=2, fontsize=8, color=TINTA)
ax.axhline(1, color=TINTA2, linestyle="--", linewidth=1, label="SerialCPU (referência = 1x)")
ax.set_xticks(list(x))
ax.set_xticklabels([rotulo[a] for a in ordem], fontsize=9)
ax.set_ylabel("Speedup em relação ao SerialCPU")
ax.set_title("Ganho dos métodos paralelos (média das palavras)")
ax.grid(axis="x", visible=False)
ax.legend(loc="upper left")
salvar(fig, "4_speedup_cpu_vs_gpu.png")

# 5) Onde a GPU gasta o tempo ----------------------------------------------------
if tem_gpu:
    gpu = (brutos[brutos.metodo == "ParallelGPU"].groupby("arquivo")
           [["tempo_ms", "transferencia_ms", "kernel_ms"]].mean().reindex(ordem))
    gpu["outros_ms"] = (gpu.tempo_ms - gpu.transferencia_ms - gpu.kernel_ms).clip(lower=0)
    partes = [("transferencia_ms", "Envio do texto para a GPU", "#2a78d6"),
              ("kernel_ms", "Execução do kernel", "#1baf7a"),
              ("outros_ms", "Leitura do resultado e liberação", "#b9b8b2")]
    fig, ax = plt.subplots(figsize=(10, 5))
    acumulado = [0.0] * len(ordem)
    for coluna, legenda, cor in partes:
        perc = (100 * gpu[coluna] / gpu.tempo_ms).tolist()
        barras = ax.bar(range(len(ordem)), perc, bottom=acumulado, color=cor, edgecolor="white", linewidth=2,
                        width=0.6, label=legenda)
        if coluna != "outros_ms":
            ax.bar_label(barras, labels=[f"{p:.0f}%" for p in perc], label_type="center", fontsize=9, color="white")
        acumulado = [a + p for a, p in zip(acumulado, perc)]
    ax.set_xticks(range(len(ordem)))
    ax.set_xticklabels([rotulo[a] for a in ordem], fontsize=9)
    ax.set_ylabel("% do tempo total da ParallelGPU")
    ax.set_ylim(0, 100)
    ax.set_title("Divisão do tempo da ParallelGPU: transferência x processamento")
    ax.grid(axis="x", visible=False)
    ax.legend(loc="upper center", bbox_to_anchor=(0.5, -0.17), ncol=3)
    salvar(fig, "5_gpu_transferencia_kernel.png")

# 6) Natureza da palavra (maior texto) -----------------------------------------
maior = ordem[-1]
fig, ax = plt.subplots(figsize=(9, 5))
largura = 0.8 / len(linhas)
for j, (metodo, t, legenda) in enumerate(linhas):
    tt = 1 if metodo == "SerialCPU" else (t if t is not None else 0)
    s = resumo[(resumo.arquivo == maior) & (resumo.metodo == metodo) & (resumo.threads == tt)].set_index("palavra").reindex(palavras)
    pos = [i + (j - (len(linhas) - 1) / 2) * largura for i in range(len(palavras))]
    barras = ax.bar(pos, s.media_ms, yerr=s.desvio_ms, width=largura, color=COR[metodo], edgecolor="white",
                    linewidth=1.5, label=legenda, error_kw={"ecolor": TINTA2, "elinewidth": 1, "capsize": 3})
    ax.bar_label(barras, labels=[fmt(v) for v in s.media_ms], padding=3, fontsize=8, color=TINTA)
ocorr = resumo[(resumo.arquivo == maior) & (resumo.metodo == "SerialCPU")].set_index("palavra").reindex(palavras)
ax.set_xticks(range(len(palavras)))
ax.set_xticklabels([f'"{p}"\n{int(o):,} ocorrências'.replace(",", ".") for p, o in zip(palavras, ocorr.ocorrencias)])
ax.set_ylabel("Tempo médio (ms)")
ax.set_title(f"Influência da palavra buscada - {nome_curto(maior)} ({fmt(arquivos[maior])} MB)")
ax.grid(axis="x", visible=False)
ax.legend(loc="upper center", bbox_to_anchor=(0.5, -0.15), ncol=3)
salvar(fig, "6_influencia_da_palavra.png")

# 7) Dispersão das amostras (todas as execuções do maior texto) -----------------
b = brutos[(brutos.arquivo == maior)]
fig, ax = plt.subplots(figsize=(10, 5))
for i, (metodo, t, nome) in enumerate(configs):
    tempos = b[(b.metodo == metodo) & (b.threads == t)].tempo_ms
    deslocamento = [((k % 5) - 2) * 0.06 for k in range(len(tempos))]
    ax.scatter([i + d for d in deslocamento], tempos, s=22, color=COR[metodo], alpha=0.75, edgecolors="white",
               linewidths=0.8, zorder=3)
    ax.hlines(tempos.mean(), i - 0.3, i + 0.3, color=TINTA, linewidth=1.5, zorder=4)
ax.set_xticks(range(len(configs)))
ax.set_xticklabels([c[2] for c in configs])
ax.set_ylabel("Tempo de cada execução (ms)")
ax.set_title(f"Todas as execuções medidas - {nome_curto(maior)} ({len(palavras)} palavras x repetições; traço = média)")
ax.grid(axis="x", visible=False)
salvar(fig, "7_dispersao_amostras.png")


# ---------------- todos os gráficos em uma imagem só ----------------
def juntar_graficos(caminhos, destino, largura=1600, espaco=40):
    """Empilha os PNG um embaixo do outro (mesma largura) e salva em uma única imagem."""
    from PIL import Image  # o Pillow já vem instalado junto com o matplotlib

    imagens = []
    for c in caminhos:
        img = Image.open(c).convert("RGB")
        altura = round(img.height * largura / img.width)
        imagens.append(img.resize((largura, altura), Image.LANCZOS))
    total = Image.new("RGB", (largura, sum(i.height for i in imagens) + espaco * (len(imagens) + 1)), "white")
    y = espaco
    for img in imagens:
        total.paste(img, (0, y))
        y += img.height + espaco
    total.save(destino)
    return total


def mostrar_com_rolagem(imagem, titulo):
    """Abre uma janela (Tkinter) com a imagem e barra de rolagem vertical (também rola com a roda do mouse)."""
    import tkinter as tk

    from PIL import ImageTk

    janela = tk.Tk()
    janela.title(titulo)
    # ajusta a imagem à largura da tela, mantendo a proporção
    largura = min(imagem.width, janela.winfo_screenwidth() - 120)
    if largura < imagem.width:
        imagem = imagem.resize((largura, round(imagem.height * largura / imagem.width)))
    altura_janela = min(imagem.height, janela.winfo_screenheight() - 150)
    janela.geometry(f"{largura + 20}x{altura_janela}")

    rolagem = tk.Scrollbar(janela, orient="vertical")
    tela = tk.Canvas(janela, width=largura, height=altura_janela, bg="white", highlightthickness=0,
                     yscrollcommand=rolagem.set, scrollregion=(0, 0, imagem.width, imagem.height))
    rolagem.config(command=tela.yview)
    rolagem.pack(side="right", fill="y")
    tela.pack(side="left", fill="both", expand=True)

    foto = ImageTk.PhotoImage(imagem)
    tela.create_image(0, 0, anchor="nw", image=foto)
    tela.foto = foto  # mantém a referência (senão o Python apaga a imagem)
    tela.bind_all("<MouseWheel>", lambda e: tela.yview_scroll(int(-e.delta / 120), "units"))  # Windows/macOS
    tela.bind_all("<Button-4>", lambda e: tela.yview_scroll(-3, "units"))  # Linux
    tela.bind_all("<Button-5>", lambda e: tela.yview_scroll(3, "units"))
    janela.mainloop()


unica = juntar_graficos(GERADOS, os.path.join(SAIDA, "0_todos_os_graficos.png"))
print("  graficos/0_todos_os_graficos.png (todos juntos)")

if "--sem-janela" not in sys.argv:
    try:
        mostrar_com_rolagem(unica, "Resultados - SerialCPU x ParallelCPU x ParallelGPU (feche a janela para terminar)")
    except Exception as erro:  # ex.: máquina sem interface gráfica
        print("Não foi possível abrir a janela (" + str(erro) + "). Veja graficos/0_todos_os_graficos.png")

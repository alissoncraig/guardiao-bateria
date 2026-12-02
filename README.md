# Guardião de Bateria 🔋

App Android (8.0+) que monitora a bateria, protege a vida útil dela e hiberna o
que gasta energia quando o celular está parado.

## O que ele faz

**Sempre (sem configuração extra)**
- Nível, temperatura, tensão, corrente, saúde, ciclos (Android 14+) e gráfico das últimas 24h
- Consumo médio (%/h) e tempo restante estimado
- Aviso para tirar do carregador ao atingir o limite (padrão 80%): é o que mais prolonga a vida útil
- Alerta de temperatura alta (padrão 40 °C), com dica diferente se estiver carregando
- Aviso de bateria baixa com atalho para a Economia de energia
- Capacidade estimada em mAh e % de desgaste (se você informar a capacidade de fábrica)
- "Otimizar tela": desliga em 30 s + brilho automático
- Ranking dos apps que você mais usa (com "Acesso de uso")

**Modo avançado (com Shizuku)**
- Após X minutos de tela desligada: **encerra os apps marcados**, **força o Doze profundo**
  e, se quiser, desliga Wi-Fi/Bluetooth. Ao ligar a tela, desfaz só o que ele mesmo mudou.
- Apps marcados ficam **restritos em segundo plano** (igual à opção "Restrita" do Android).
- **Liga a Economia de energia sozinho** na bateria baixa e desliga ao conectar o carregador.
- No carregador ele não desliga a rede (deixa backups e atualizações rodarem).

## Por que o Shizuku?
O Android não deixa um app comum fechar outros apps nem desligar o Wi-Fi. As opções são
root (inseguro, perde garantia) ou o **Shizuku**, que dá ao app o mesmo nível de acesso
do cabo ADB, sem root e revogável a qualquer momento.

## Segurança
- **Sem permissão de INTERNET**: nada sai do celular. Sem backup na nuvem.
- Nenhum comando livre: só uma lista fechada (`am force-stop`, `cmd appops`, `svc wifi/bluetooth`,
  `dumpsys deviceidle`, `settings put global low_power`), com argumentos validados por regex.
- Os comandos são executados sem shell (argumentos separados), então não há injeção.
- Validação dupla: no app (`ShellCommand.kt`) e no processo privilegiado (`ShellService.kt`).
- Apps do sistema, Google Play Services, telefone e o próprio Shizuku nunca podem ser encerrados.
- Componentes internos não são exportados; o receptor de boot valida a ação recebida.

## Como gerar o APK (pelo celular, sem PC)
1. Crie um repositório no GitHub e envie esta pasta.
2. A aba **Actions** compila sozinha (workflow "Gerar APK", ~5 min).
3. Abra github.com/alissoncraig/guardiao-bateria/releases/latest → toque em `GuardiaoBateria.apk` → instale.
   (permita "instalar apps desconhecidos" para o navegador/arquivos).

Ou abra no Android Studio e clique em Run.

## Primeira configuração
1. Abra o app e conceda as permissões do cartão **Permissões** (todas têm botão).
   - "Rodar sem ser morto pelo sistema" é importante em Samsung/Xiaomi/Motorola.
2. Instale o **Shizuku** (Play Store) → abra → "Iniciar via depuração sem fio"
   (Opções do desenvolvedor → Depuração por Wi-Fi → parear). Volte ao app → **Permitir**.
   - Sem root, o Shizuku precisa ser iniciado de novo após cada reinicialização do celular.
3. Marque em **Apps para hibernar** os que mais gastam (redes sociais, jogos, lojas).
   Não marque apps que precisam avisar na hora (WhatsApp, banco com token, despertador).

## Estrutura
| Arquivo | Função |
|---|---|
| `GuardService.kt` | Serviço leve por eventos: bateria, tela ligada/desligada, alertas |
| `Hibernator.kt` | Hibernação/restauração e economia automática |
| `ShellCommand.kt` / `ShellService.kt` | Lista fechada de comandos + execução privilegiada |
| `ShizukuShell.kt` | Conexão com o Shizuku |
| `BatteryReader.kt` / `BatteryLog.kt` | Leitura da bateria e histórico local (7 dias) |
| `MainActivity.kt` | Interface (Jetpack Compose) |

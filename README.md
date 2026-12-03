# Guardião de Bateria 🔋 (v2 — modo simples, sem Shizuku)

App Android (8.0+) que monitora a bateria, protege a vida útil dela e mostra o que está
drenando energia. Não precisa de root, Shizuku nem depuração ligada.

## Funções
- Nível, temperatura, tensão, corrente, saúde, ciclos (Android 14+) e gráfico de 24h
- Consumo médio (%/h) e tempo restante estimado
- **Aviso para tirar do carregador** no limite (padrão 80%): é o que mais prolonga a vida útil
- **Alerta de temperatura** (padrão 40 °C)
- **Gasto com a tela desligada**: mede sozinho e avisa se passar do limite (padrão 2%/h)
- **Ranking de apps** por tempo na tela + tempo em 2º plano, com botão **Restringir**
  (abre a tela do app para marcar a bateria como "Restrito", uma vez só)
- Bateria baixa: atalho para Economia de energia, ou **liga sozinho** se liberado (abaixo)
- "Otimizar tela": desliga em 30 s + brilho automático
- Registro de erros na tela, para diagnóstico

## Economia automática (opcional, uma vez só)
Num PC com ADB, com "Depuração USB" e "Depuração USB (Configurações de segurança)" ligadas:

    adb shell pm grant com.alisson.bateria android.permission.WRITE_SECURE_SETTINGS

Depois desligue as Opções do desenvolvedor. A permissão continua após reiniciar.

## Segurança
- **Sem permissão de INTERNET**: nada sai do celular. Sem backup na nuvem.
- Nenhum componente exportado além da tela inicial e do receptor de boot (que valida a ação).
- Não executa comandos nem pede acessibilidade.

## Baixar
github.com/alissoncraig/guardiao-bateria/releases/latest → `GuardiaoBateria.apk`.
Cada push na `main` gera uma versão nova automaticamente.

## Xiaomi / HyperOS
Configurações → Apps → Guardião de Bateria → **Inicialização automática** ligada e
**Economia de bateria → Sem restrições**, senão o sistema fecha o monitoramento.

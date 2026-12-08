# Auto Click-X

**Precisão em suas mãos.**

Projeto Android nativo em Kotlin, preparado para ser enviado a um repositório GitHub e compilado pelo GitHub Actions.

## O que esta versão contém

- Interface principal com identidade azul metálica/prateada.
- Atalho para solicitar permissão de sobreposição e ativação do serviço de acessibilidade.
- Alvo Único com painel flutuante, ponteiro reposicionável, Play/Pause e configuração de intervalo.
- Múltiplos Alvos com ponteiros numerados Click, Deslizar e Pressionar; controles `+`, `−`, deslizar e pressionar; edição ao tocar no ponteiro; movimentação por segurar e arrastar; personalização de imagem PNG.
- Modos Único e Sequência.
- Persistência local dos ponteiros e configurações. As posições dos ponteiros não são gravadas.
- Rec-Click com painel Play/Pause, Carregar e Fechar, biblioteca de Saves, gravação experimental, reprodução e botão flutuante para executar o último Save carregado.
- Workflow do GitHub Actions que compila `app-debug.apk` e publica o APK como artefato.

## Limitação importante do Rec-Click

A captura incluída nesta primeira versão é **experimental e baseada em eventos de acessibilidade** (`TYPE_VIEW_CLICKED`, `TYPE_VIEW_LONG_CLICKED` e `TYPE_VIEW_SCROLLED`). O Android não fornece a um aplicativo comum uma API universal que grave cada movimento físico de dedo, com coordenadas e duração exatas, em todos os aplicativos.

Consequências:

- Cliques são registrados usando o centro do elemento de interface exposto pelo aplicativo.
- Clique longo é aproximado como Pressionar com 700 ms; a duração física exata não é fornecida pelo evento.
- Rolagem é convertida em um deslize aproximado.
- Jogos, interfaces desenhadas em Canvas/OpenGL e aplicativos que não expõem eventos de acessibilidade podem não gerar eventos graváveis.
- Portanto, a reprodução do Rec-Click não deve ser considerada uma cópia exata de qualquer sessão. O código deixa essa limitação visível na interface.

O objetivo desta versão é fornecer uma base compilável e testável; o Rec-Click universal exige um protótipo separado de captura de entrada, validação no aparelho e análise das restrições do Android. Não foi implementado nenhum método oculto, root ou bypass do sistema.

## Limitações do motor de gestos

O Android cancela um gesto em andamento quando outro serviço chama `dispatchGesture`. Por isso, o projeto utiliza uma fila central para evitar cancelamentos. No modo Único, cada ponteiro possui seu próprio agendamento, mas os gestos enviados ao Android são serializados pela fila; eles não são garantidamente executados em paralelo. Intervalos muito curtos podem formar fila, e a proteção interrompe a execução se a fila exceder o limite interno.

## Requisitos

- JDK 17.
- Gradle 8.9.
- Android SDK Platform 35 e Build Tools 35.0.0 para compilar.
- Android 8.0 (API 26) ou superior para instalar esta build.
- O serviço de acessibilidade deve ser habilitado manualmente pelo usuário.
- A permissão especial de exibição sobre outros aplicativos deve ser concedida manualmente.

## Compilar pelo GitHub Actions

1. Crie um repositório no GitHub, por exemplo `AutoClickX`.
2. Envie o conteúdo desta pasta para a raiz do repositório. A pasta `.github/workflows` precisa ser preservada.
3. Faça `push` para a branch `main` ou `master`, ou abra **Actions** e execute **Build Auto Click-X APK** manualmente.
4. Quando a execução terminar com sucesso, abra a execução do workflow e baixe o artefato `AutoClickX-debug-apk`.
5. Dentro do ZIP do artefato estará `app-debug.apk`.

### Enviar a partir do Termux

Depois de extrair o ZIP do projeto no Termux e criar um repositório vazio no GitHub, entre na pasta `AutoClickX` e execute:

```bash
pkg update
pkg install git unzip

# Descompacte o ZIP baixado antes de entrar na pasta do projeto.
# Exemplo: unzip AutoClickX_GitHub_Projeto.zip
cd AutoClickX

git init -b main
git add .
git commit -m "Initial Auto Click-X project"
git remote add origin https://github.com/SEU_USUARIO/AutoClickX.git
git push -u origin main
```

Substitua `SEU_USUARIO` e o nome do repositório pelos seus dados. O upload pelo navegador do GitHub também funciona, desde que todos os arquivos e pastas ocultas, especialmente `.github/workflows`, sejam enviados.

## Instalação e primeira configuração

1. Instale o APK gerado.
2. Abra o Auto Click-X.
3. Conceda **Exibir sobre outros aplicativos**.
4. Em **Acessibilidade**, ative **Auto Click-X — Automação**.
5. Volte ao aplicativo e habilite um dos modos.

O Android pode mostrar avisos adicionais sobre serviços de acessibilidade. Leia a explicação antes de autorizar.

## Permissões declaradas

- `SYSTEM_ALERT_WINDOW`: exibir painéis e ponteiros flutuantes.
- Serviço de acessibilidade com `canPerformGestures`: enviar gestos configurados pelo usuário.
- `canRetrieveWindowContent`: consultar os limites do elemento que emitiu um evento de clique/rolagem, para estimar uma posição no Rec-Click. A implementação não lê texto digitado ou conteúdo de campos.

Não são declaradas permissões de câmera, microfone, localização, contatos, SMS ou acesso geral ao armazenamento. O seletor de documentos do Android é usado para a imagem PNG.

## Estrutura

```text
AutoClickX/
├── .github/workflows/android-build.yml
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/autoclickx/app/
│       │   ├── MainActivity.kt
│       │   ├── Models.kt
│       │   ├── AutomationEngine.kt
│       │   ├── AutomationAccessibilityService.kt
│       │   └── OverlayController.kt
│       └── res/
│           ├── values/
│           └── xml/
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

## Estado desta entrega

É uma primeira implementação funcional de base, não uma versão final certificada. A compilação final deve ser confirmada pelo workflow do GitHub. Antes de usar em aplicativos importantes, teste os gestos em um ambiente não sensível e confirme que cada ação se comporta como esperado.

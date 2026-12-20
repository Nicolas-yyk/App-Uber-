# RotaLucro Copiloto — Projeto Android Nativo (APK)

Aplicativo Android nativo em **Kotlin** que funciona como o Gigu: lê automaticamente as ofertas da **Uber Driver**, **99 Motorista** e **inDrive** em tempo real usando **AccessibilityService**, exibe a barra flutuante arrastável com **R$/Km**, **R$/Hora**, **Nota**, **R$/Min**, duração/distância (`0h32m • 14,2km`) e lucro líquido por cima do mapa, e avisa por **voz em português + bipes**.

## Como gerar o APK (2 formas fáceis)

### Opção 1 — Pela nuvem no GitHub (sem instalar nada no PC)
1. Extraia este ZIP em um repositório novo no GitHub.
2. Abra a aba **Actions** do repositório.
3. Clique em **Build RotaLucro APK** → **Run workflow**.
4. Ao finalizar (~2 minutos), baixe o arquivo **`RotaLucro-Copiloto-APK`** (`app-debug.apk`) e envie para o celular do seu amigo instalar!

### Opção 2 — Pelo Android Studio
1. Abra a pasta `android-copilot` no **Android Studio**.
2. Aguarde a sincronização automática do Gradle.
3. Clique em **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Envie o `app-debug.apk` gerado em `app/build/outputs/apk/debug/` para o celular Android.

## Como ativar no celular Android
1. Instale o APK (autorize *Fontes desconhecidas* se solicitado).
2. Abra o **RotaLucro Copiloto**.
3. Toque em **Ativar sobreposição (Janela flutuante)** e permita.
4. Toque em **Ativar Acessibilidade (Uber / 99 / inDrive)** → em Android 13/14+, caso apareça "Configuração restrita", abra *Configurações → Apps → RotaLucro Copiloto → menu ⋮ → Permitir configurações restritas* e depois ative a Acessibilidade.
5. Configure suas metas de **R$/Km**, **R$/Hora**, **Custo/km** e **Nota mínima**, salve e toque em **Testar barra flutuante agora**.
6. Pronto! Quando tocar uma corrida na Uber, 99 ou inDrive, a barra aparece automaticamente por cima do mapa com alerta de voz.

## Arquivos principais
- `app/src/main/java/br/com/rotalucro/copiloto/RideAccessibilityService.kt` — lê a tela da Uber, 99 e inDrive automaticamente.
- `app/src/main/java/br/com/rotalucro/copiloto/RideOfferParser.kt` — extrai R$, km, min, nota e calcula as 4 barras do semáforo.
- `app/src/main/java/br/com/rotalucro/copiloto/FloatingOverlayService.kt` — desenha a barra estilo Gigu arrastável sobre o mapa e fala o veredito.
- `app/src/main/java/br/com/rotalucro/copiloto/MainActivity.kt` — tela de permissões, metas, teste imediato e histórico.
- `app/src/main/res/layout/overlay_gigu_bar.xml` — layout visual da barra flutuante.

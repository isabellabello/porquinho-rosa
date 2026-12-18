# 🐷 Porquinho Rosa

Um app de finanças pessoais fofo e gamificado, no estilo dos apps de hábito. Você anota o que entra e o que sai, e o porquinho voador acompanha tudo, comemorando quando o dinheiro vai bem e ficando preocupado quando os gastos correm rápido demais.

Feito para uso pessoal e em família, instalado direto no Android por arquivo `.apk`.

## O que o app faz

- **Entradas e saídas** com categoria, forma de pagamento e valores fixos que se repetem todo mês. Nas entradas dá para criar categorias próprias.
- **Compras parceladas** que já aparecem certinhas nos meses seguintes.
- **Para onde foi o dinheiro:** gráfico por categoria, gastos fixos e variáveis em detalhe e limites de gasto para cada categoria.
- **Histórico** mês a mês e relatório mensal, trimestral ou anual para compartilhar.
- **Sonhos:** juntar dinheiro para o que você quiser e gastar até um limite no mês.
- **Missões diárias, ofensiva e pigcoins** para gastar na Lojinha de acessórios do porquinho. Dá para marcar os dias sem nenhuma saída. O dia é conferido pela hora da internet.
- **Lembrete diário** no horário que você escolher, para não esquecer de anotar. É feito pelo próprio celular, sem servidor.
- **Amigos do Porquinho Rosa** que chegam a cada conquista, cada um com a sua história.
- **Primeiro acesso guiado:** em poucas telas o app já fica configurado com a renda, as contas fixas, uma meta e um limite.
- Modo claro e escuro, escolhido no menu ••• ou seguindo o celular.

## Privacidade

- Tudo o que é anotado fica guardado **só no celular**, dentro do próprio app. Não existe servidor, conta nem login.
- O app só usa a internet para baixar as fontes das letras, conferir a hora das missões e procurar versões novas. Sem internet, dá para anotar normalmente; só as missões e as pigcoins esperam.
- O Android não copia os dados para a nuvem.
- Para não perder os dados ao trocar de celular, use **Menu › Backup › Baixar backup** e guarde o arquivo fora do celular. Ele é criptografado e só abre no app. Depois, use **Abrir backup** no app novo. As pigcoins só voltam em um celular que está começando e se o arquivo não tiver sido alterado.

## Como o APK é gerado

O APK é montado automaticamente pelo **GitHub Actions** (arquivo `.github/workflows/gerar-apk.yml`). A chave que assina o app **não fica no repositório**: ela é guardada nos **Secrets** do GitHub e só é usada durante a montagem.

### Secrets

Cadastre em **Settings › Secrets and variables › Actions › New repository secret**:

| Nome | O que é |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | A chave de assinatura (arquivo `.keystore`) convertida em texto base64 |
| `ANDROID_KEYSTORE_PASSWORD` | Senha do arquivo da chave |
| `ANDROID_KEY_ALIAS` | Nome da chave dentro do arquivo |
| `ANDROID_KEY_PASSWORD` | Senha da chave |

> ⚠️ Use sempre a **mesma chave de assinatura**. Se ela mudar, o Android não deixa instalar a versão nova por cima da antiga e seria preciso desinstalar o app, perdendo os dados.

Para criar uma chave nova, com o Java instalado:

```bash
keytool -genkeypair -alias porquinhorosa -keyalg RSA -keysize 4096 -validity 10000 \
  -storetype PKCS12 -keystore porquinho-rosa.keystore -dname "CN=Porquinho Rosa"
```

E para transformar em texto base64:

```bash
# Linux / macOS
base64 -w0 porquinho-rosa.keystore

# Windows (PowerShell)
[Convert]::ToBase64String([IO.File]::ReadAllBytes("porquinho-rosa.keystore"))
```

### Publicar uma versão

1. Em `versao.properties`, mude o número e o nome da versão.
2. Em `NOVIDADES.md`, escreva o que mudou.
3. Envie os arquivos para a branch `main`. O **Actions** monta o APK e publica a versão em **Releases** com o título, a descrição e o arquivo prontos.

Se o número não mudar, o APK é montado só para conferência (fica em **Artifacts**) e nada é publicado.

| Tipo de mudança | Exemplo |
| --- | --- |
| Correção pequena | `1.1.0` → `1.1.1` |
| Novidade | `1.1.0` → `1.2.0` |
| Mudança muito grande | `1.1.0` → `2.0.0` |

Cada versão instala por cima da anterior sem apagar os dados.

### Atualização automática

Ao abrir, o app confere a Release mais recente deste repositório. Se houver uma versão nova, aparece o aviso **"Oinc! A versão 1.2.0 chegou"** na tela inicial. Ao tocar em **Atualizar**, o app baixa o APK com uma barra de progresso e, em **Instalar**, abre o instalador do Android; a pessoa só confirma.

- Funciona com o repositório **público** (o app consulta o GitHub sem senha nem token).
- O app só aceita APKs publicados nas Releases do próprio repositório, e o Android só instala por cima se a assinatura for a mesma.
- Na primeira atualização, o Android pede para permitir que o Porquinho Rosa instale apps. É só permitir e tocar em **Atualizar** de novo.

## Como instalar no celular

1. Mande o `.apk` para o celular (WhatsApp, e-mail, Google Drive ou cabo USB).
2. Toque no arquivo. O Android vai pedir para **permitir a instalação de apps desta fonte**: permita.
3. Se o Play Protect avisar que o app é desconhecido, toque em **Mais detalhes › Instalar mesmo assim**. Isso é normal para apps que não estão na Play Store.
4. Pronto: o Porquinho Rosa aparece na tela inicial.

Requer Android 7.0 ou mais novo.

## Estrutura do projeto

```
.github/workflows/gerar-apk.yml   Montagem automática do APK
app/src/main/assets/www/index.html  O app inteiro (telas, estilos e lógica)
app/src/main/java/.../MainActivity.java  Abre o app em tela cheia no Android
app/src/main/java/.../Lembrete.java      Notificação do lembrete diário
app/src/main/res/                 Ícone, nome e cores do app
app/build.gradle.kts              Configuração do Android (assinatura)
versao.properties                 Número e nome da versão
NOVIDADES.md                      Texto da versão, usado na página de Releases
```

Para mudar algo no app, edite `app/src/main/assets/www/index.html`. Ele também abre direto no navegador do computador para testar.

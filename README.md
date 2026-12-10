# 🐷 Porquinho Rosa

Um app de finanças pessoais fofo e gamificado, no estilo dos apps de hábito. Você anota o que entra e o que sai, e o porquinho voador acompanha tudo, comemorando quando o dinheiro vai bem e ficando preocupado quando os gastos correm rápido demais.

Feito para uso pessoal e em família, instalado direto no Android por arquivo `.apk`, sem Play Store.

## O que o app faz

- **Entradas e saídas** com categoria, tipo (essencial, supérfluo, ocasional), forma de pagamento e saídas fixas que se repetem todo mês.
- **Compras parceladas** que já aparecem certinhas nos meses seguintes.
- **Para onde foi o dinheiro:** gráfico por categoria e limites de gasto para cada uma.
- **Histórico** mês a mês e relatório mensal, trimestral ou anual para compartilhar.
- **Metas:** juntar dinheiro para um objetivo e gastar até um limite no mês.
- **Missões diárias, ofensiva e pigcoins** para gastar na Lojinha de acessórios do porquinho.
- **Amigos do Porquinho Rosa** que chegam a cada conquista.
- **Primeiro acesso guiado:** em poucas telas o app já fica configurado com a renda, as contas fixas, uma meta e um limite.
- Tema claro e escuro, seguindo o celular.

## Privacidade

- Tudo o que é anotado fica guardado **só no celular**, dentro do próprio app. Não existe servidor, conta nem login.
- O app só usa a internet para baixar as fontes das letras. Sem internet, ele funciona normalmente com a fonte padrão do celular.
- Para não perder os dados ao trocar de celular, use **Informações › Copiar backup** e guarde o texto em um lugar seguro. Depois, use **Restaurar backup** no app novo.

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

> ⚠️ Use sempre a **mesma chave**. Se ela mudar, o Android não deixa instalar a versão nova por cima da antiga e seria preciso desinstalar o app, perdendo os dados.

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

### Gerar uma versão

1. Abra a aba **Actions**, escolha **Gerar APK** e clique em **Run workflow**. Ele também roda sozinho a cada mudança na branch `main`.
2. Espere a execução ficar verde (leva poucos minutos).
3. Abra a execução e baixe o arquivo em **Artifacts**. Ele vem dentro de um `.zip`; o `.apk` está lá dentro.

Cada execução gera uma versão nova (`1.0.1`, `1.0.2`…), que instala por cima da anterior sem apagar os dados.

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
app/src/main/res/                 Ícone, nome e cores do app
app/build.gradle.kts              Configuração do Android (versão, assinatura)
```

Para mudar algo no app, edite `app/src/main/assets/www/index.html`. Ele também abre direto no navegador do computador para testar.

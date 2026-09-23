# Mobile — Frontend/UI (Afonso)

App Expo (React Native + TypeScript) com 3 ecrãs: Pesquisa → Lista de opções → Detalhe da rota.

## Correr o projeto

```
cd mobile
npm install
npm start
```

## Estrutura

```
src/
  screens/        SearchScreen, ResultsScreen, RouteDetailScreen
  navigation/      stack de navegação (React Navigation)
  services/api.ts  chamada ao backend (POST /rotas), com fallback para dados mock
  types/route.ts   contrato partilhado com o backend
```

## Por fazer

- [ ] Ligar `services/api.ts` ao endpoint real do Diogo assim que estiver disponível
- [ ] Substituir o placeholder de mapa em `RouteDetailScreen` pelo componente do Robalo
- [ ] Autocomplete de origem/destino
- [ ] Estado vazio/erro mais trabalhado visualmente

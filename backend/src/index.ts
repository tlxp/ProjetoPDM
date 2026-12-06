// Em produção as variáveis vêm do ambiente; localmente do .env.
try { process.loadEnvFile(); } catch {}

import express from "express";
import cors from "cors";
import rotasRouter from "./routes/rotas";
import autocompleteRouter from "./routes/autocomplete";

const app = express();
const PORT = process.env.PORT ?? 3000;

app.use(cors());
app.use(express.json());

app.use("/rotas", rotasRouter);
app.use("/autocomplete", autocompleteRouter);

app.get("/health", (_req, res) => res.json({ status: "ok" }));

app.listen(PORT, () => {
  console.log(`Backend a correr em http://localhost:${PORT}`);
});

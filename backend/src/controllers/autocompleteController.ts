
import { Request, Response } from "express";

export async function getAutocomplete(req: Request, res: Response) {
  const query = String(req.query.q ?? "").trim();

  try {
    const response = await fetch(
      `http://127.0.0.1:8001/autocomplete?q=${encodeURIComponent(query)}`
    );

    const data = await response.json();

    return res.status(response.status).json(data);

  } catch (error) {
    console.error("Erro ao contactar o motor Python:", error);

    return res.status(503).json({
      error: "O motor de paragens não está disponível"
    });
  }
}

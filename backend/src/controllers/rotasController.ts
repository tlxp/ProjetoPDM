
import { Request, Response } from "express";
import { SearchRoutesRequest } from "../types/route";

export async function postRotas(req: Request, res: Response) {
  const body = req.body as Partial<SearchRoutesRequest>;

  if (!body.origin || !body.destination) {
    return res.status(400).json({
      error: "origin e destination são obrigatórios"
    });
  }

  try {
    const response = await fetch("http://127.0.0.1:8001/rotas", {
      method: "POST",
      headers: {
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        ...body,
        sortBy: body.sortBy ?? "DURATION"
      })
    });

    const data = await response.json();

    return res.status(response.status).json(data);

  } catch (error) {
    console.error("Erro ao contactar o motor Python:", error);

    return res.status(503).json({
      error: "O motor de rotas não está disponível"
    });
  }
}

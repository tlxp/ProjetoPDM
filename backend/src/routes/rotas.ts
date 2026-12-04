import { Router } from "express";
import { postRotas } from "../controllers/rotasController";

const router = Router();

router.post("/", postRotas);

export default router;

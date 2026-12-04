import { Router } from "express";
import { getAutocomplete } from "../controllers/autocompleteController";

const router = Router();

router.get("/", getAutocomplete);

export default router;

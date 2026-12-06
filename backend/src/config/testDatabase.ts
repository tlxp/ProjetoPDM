import { pool } from "./database";

async function testDatabase() {
    try {
        const result = await pool.query("SELECT NOW()");

        console.log("Ligacao ao Neon estabelecida com sucesso!");
        console.log("Hora do servidor:", result.rows[0].now);
    } catch (error) {
        console.error("Erro ao ligar ao Neon:", error);
    } finally {
        await pool.end();
    }
}

testDatabase();
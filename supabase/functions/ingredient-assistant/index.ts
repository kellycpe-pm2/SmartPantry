import { serve } from "https://deno.land/std@0.224.0/http/server.ts";

const GROQ_API_URL =
  "https://api.groq.com/openai/v1/chat/completions";

const GROQ_MODEL = "openai/gpt-oss-120b";

const ALLOWED_CATEGORIES = [
  "Vegetable",
  "Fruit",
  "Meat",
  "Poultry",
  "Seafood",
  "Dairy & Eggs",
  "Grains & Noodles",
  "Legumes & Nuts",
  "Oils & Fats",
  "Spices & Herbs",
  "Condiments & Sauces",
  "Baking & Sweeteners",
  "Canned & Jarred",
  "Frozen Foods",
  "Beverages",
  "Other",
] as const;

const ALLOWED_UNITS = [
  "g",
  "kg",
  "mL",
  "L",
] as const;

// Typical weight in grams for 1 standard piece of common ingredients
const SINGLE_PIECE_GRAMS: Record<string, number> = {
  apple: 182,
  banana: 118,
  orange: 131,
  lemon: 58,
  lime: 67,
  tomato: 123,
  potato: 173,
  onion: 110,
  garlic: 5,
  carrot: 61,
  egg: 50,
  avocado: 150,
  cucumber: 201,
  pepper: 119,
};

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function jsonResponse(
  data: unknown,
  status = 200
): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      ...corsHeaders,
      "Content-Type": "application/json",
    },
  });
}

function sanitizeCategory(raw: unknown): string {
  const val = String(raw ?? "").trim();
  const exact = ALLOWED_CATEGORIES.find(
    (c) => c.toLowerCase() === val.toLowerCase()
  );
  if (exact) return exact;

  const lower = val.toLowerCase();
  if (lower.includes("veg")) return "Vegetable";
  if (lower.includes("fruit")) return "Fruit";
  if (lower.includes("poultry") || lower.includes("chicken")) return "Poultry";
  if (lower.includes("meat") || lower.includes("beef") || lower.includes("pork")) return "Meat";
  if (lower.includes("seafood") || lower.includes("fish") || lower.includes("shrimp")) return "Seafood";
  if (lower.includes("dairy") || lower.includes("egg") || lower.includes("milk")) return "Dairy & Eggs";
  if (lower.includes("grain") || lower.includes("rice") || lower.includes("noodle")) return "Grains & Noodles";
  if (lower.includes("legume") || lower.includes("nut") || lower.includes("bean")) return "Legumes & Nuts";
  if (lower.includes("oil") || lower.includes("fat")) return "Oils & Fats";
  if (lower.includes("spice") || lower.includes("herb")) return "Spices & Herbs";
  if (lower.includes("condiment") || lower.includes("sauce")) return "Condiments & Sauces";
  if (lower.includes("bak") || lower.includes("sweet") || lower.includes("sugar")) return "Baking & Sweeteners";
  if (lower.includes("can") || lower.includes("jar")) return "Canned & Jarred";
  if (lower.includes("frozen")) return "Frozen Foods";
  if (lower.includes("beverage") || lower.includes("drink")) return "Beverages";
  return "Other";
}

function isCountUnit(raw: unknown): boolean {
  const val = String(raw ?? "").trim().toLowerCase();
  return [
    "pc",
    "pcs",
    "piece",
    "pieces",
    "count",
    "unit",
    "units",
    "item",
    "items",
  ].includes(val);
}

function sanitizeUnit(raw: unknown): string {
  const val = String(raw ?? "").trim().toLowerCase();
  if (!val) return "g";
  if (val === "g" || val === "gram" || val === "grams") return "g";
  if (val === "kg" || val === "kilogram" || val === "kilograms") return "kg";
  if (
    val === "ml" ||
    val === "milliliter" ||
    val === "milliliters" ||
    val === "millilitre" ||
    val === "millilitres"
  ) {
    return "mL";
  }
  if (
    val === "l" ||
    val === "liter" ||
    val === "liters" ||
    val === "litre" ||
    val === "litres"
  ) {
    return "L";
  }
  return "g";
}

function lookupSinglePieceGrams(name: string): number | null {
  const lower = name.toLowerCase();
  for (const [key, grams] of Object.entries(SINGLE_PIECE_GRAMS)) {
    if (lower.includes(key)) {
      return grams;
    }
  }
  return null;
}

function sanitizeUnitQuantity(
  raw: unknown,
  rawUnit: unknown,
  unit: string,
  ingredientName: string
): number {
  const num = Number(raw);
  const hadCountUnit = isCountUnit(rawUnit);
  const pieceGrams = lookupSinglePieceGrams(ingredientName);

  if (
    unit === "g" &&
    (hadCountUnit || (pieceGrams !== null && Number.isFinite(num) && num > 0 && num < 30))
  ) {
    const count = Number.isFinite(num) && num > 0 ? num : 1;
    const perPiece = pieceGrams ?? 100;
    return Math.round(count * perPiece * 100) / 100;
  }

  if (Number.isFinite(num) && num > 0) {
    return Math.round(num * 100) / 100;
  }

  if (unit === "g" && pieceGrams !== null) {
    return pieceGrams;
  }

  switch (unit) {
    case "kg":
    case "L":
      return 1;
    case "mL":
      return 500;
    case "g":
    default:
      return 500;
  }
}

async function callGroq(
  messages: Array<{ role: string; content: string }>,
  jsonMode = false
): Promise<string> {
  const apiKey = Deno.env.get("GROQ_API_KEY");

  if (!apiKey) {
    throw new Error("GROQ_API_KEY is not configured.");
  }

  const requestBody: Record<string, unknown> = {
    model: GROQ_MODEL,
    messages,
    max_completion_tokens: 2048,
  };

  if (jsonMode) {
    requestBody.response_format = {
      type: "json_object",
    };
  }

  const response = await fetch(GROQ_API_URL, {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${apiKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(requestBody),
  });

  const responseText = await response.text();

  if (!response.ok) {
    console.error("Groq API error:", response.status, responseText);

    throw new Error(
      `Groq API request failed (${response.status}).`
    );
  }

  const result = JSON.parse(responseText);

  const content =
    result.choices?.[0]?.message?.content;

  if (!content) {
    throw new Error("Groq returned an empty response.");
  }

  return content;
}

async function suggestIngredient(
  ingredientName: string
) {
  const systemPrompt = `
You are SmartPantry, an intelligent food ingredient assistant.

Your task is to identify food ingredients and provide useful
storage advice, unit quantity, and expiry information.

Return ONLY a valid JSON object with these exact fields:

{
  "normalizedName": "string",
  "category": "string",
  "unit": "string",
  "unitQuantity": 182,
  "minExpiryDays": 0,
  "maxExpiryDays": 0,
  "description": "string"
}

Rules:
- Normalize the ingredient name (for example, "1 piece apple" -> "Apple", "1 banana" -> "Banana").
- "category" MUST be one of these exact values:
  ${ALLOWED_CATEGORIES.join(", ")}
- "unit" MUST be one of these exact values:
  ${ALLOWED_UNITS.join(", ")}
- NEVER use piece, pcs, count, or any other unit. Whenever the user enters a piece or count of an ingredient (such as "1 piece apple", "1 banana", "1 egg", "1 onion"), set "unit": "g" and set "unitQuantity" to the realistic weight in grams for that piece count (for example, ~182g for 1 medium apple, ~118g for 1 medium banana, ~50g for 1 large egg, ~110g for 1 medium onion).
- If the ingredient is not given by piece count, "unitQuantity" must be a positive number representing a realistic typical package or batch amount for the chosen "unit" (for example, 300 to 500 for "g", 1 for "kg", 250 to 1000 for "mL", 1 for "L").
- Expiry days must be reasonable whole numbers.
- minExpiryDays must not exceed maxExpiryDays.
- "description" is REQUIRED and MUST contain BOTH: (1) a brief description of what the ingredient is, AND (2) practical storage advice (where to store it such as pantry, fridge, or freezer, how to seal or keep it fresh, and what to avoid) in 1–2 clear sentences.
- Do not include Markdown.
- Do not include text outside the JSON object.
`;

  const content = await callGroq(
    [
      {
        role: "system",
        content: systemPrompt,
      },
      {
        role: "user",
        content: `Ingredient: ${ingredientName}`,
      },
    ],
    true
  );

  let suggestion;

  try {
    suggestion = JSON.parse(content);
  } catch {
    throw new Error(
      "AI returned invalid JSON for ingredient suggestion."
    );
  }

  const requiredFields = [
    "normalizedName",
    "category",
    "unit",
    "unitQuantity",
    "minExpiryDays",
    "maxExpiryDays",
    "description",
  ];

  for (const field of requiredFields) {
    if (suggestion[field] === undefined || suggestion[field] === null) {
      throw new Error(
        `AI suggestion is missing field: ${field}`
      );
    }
  }

  const cleanUnit = sanitizeUnit(suggestion.unit);
  const cleanCategory = sanitizeCategory(suggestion.category);
  const cleanName = String(suggestion.normalizedName ?? ingredientName).trim();
  const cleanUnitQuantity = sanitizeUnitQuantity(
    suggestion.unitQuantity,
    suggestion.unit,
    cleanUnit,
    cleanName
  );
  const rawDesc = String(suggestion.description ?? suggestion.storageAdvice ?? "").trim();
  const cleanDescription =
    rawDesc ||
    `${cleanName} is a pantry/fresh ingredient. Store it in a cool, dry pantry or in the fridge/freezer as appropriate, keep it sealed or protected from excess moisture, and avoid direct heat or sunlight.`;

  return {
    normalizedName: cleanName,
    category: cleanCategory,
    unit: cleanUnit,
    unitQuantity: cleanUnitQuantity,
    minExpiryDays: Number(suggestion.minExpiryDays) || 0,
    maxExpiryDays: Number(suggestion.maxExpiryDays) || 0,
    description: cleanDescription,
  };
}

async function chatWithIngredient(
  ingredientName: string,
  message: string,
  history: Array<{ role: string; text: string }>
) {
  const systemPrompt = `
You are SmartPantry's ingredient assistant.

Help users with:
- Food storage advice
- Ingredient shelf life
- Food freshness
- Cooking suggestions
- Food waste reduction
- Ingredient substitutions

Current ingredient: ${ingredientName}

Give friendly, clear and practical answers. When users ask about weights or quantities by piece (such as 1 piece of any ingredient), always answer with realistic gram ("g") weights.

Do not claim that food is safe to eat just because it looks normal.
Remind users to follow food safety practices when appropriate.
`;

  const messages: Array<{
    role: string;
    content: string;
  }> = [
    {
      role: "system",
      content: systemPrompt,
    },
  ];

  for (const item of history) {
    if (
      (item.role === "user" || item.role === "assistant") &&
      typeof item.text === "string"
    ) {
      messages.push({
        role: item.role,
        content: item.text,
      });
    }
  }

  messages.push({
    role: "user",
    content: message,
  });

  return await callGroq(messages);
}

serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", {
      headers: corsHeaders,
    });
  }

  if (req.method !== "POST") {
    return jsonResponse(
      { error: "Method not allowed." },
      405
    );
  }

  try {
    const authorization =
      req.headers.get("Authorization");

    if (!authorization) {
      return jsonResponse(
        {
          error: "Missing authorization header.",
        },
        401
      );
    }

    const body = await req.json();

    const action = body.action;
    const ingredientName = body.ingredientName;

    if (
      typeof ingredientName !== "string" ||
      !ingredientName.trim()
    ) {
      return jsonResponse(
        {
          error: "Ingredient name is required.",
        },
        400
      );
    }

    if (action === "suggest") {
      const suggestion =
        await suggestIngredient(ingredientName);

      return jsonResponse({
        suggestion,
      });
    }

    if (action === "chat") {
      const message = body.message;

      if (
        typeof message !== "string" ||
        !message.trim()
      ) {
        return jsonResponse(
          {
            error: "Chat message is required.",
          },
          400
        );
      }

      const history = Array.isArray(body.history)
        ? body.history
        : [];

      const reply = await chatWithIngredient(
        ingredientName,
        message,
        history
      );

      return jsonResponse({
        reply,
      });
    }

    return jsonResponse(
      {
        error: "Invalid action. Use suggest or chat.",
      },
      400
    );

  } catch (error) {
    console.error("Ingredient assistant error:", error);

    return jsonResponse(
      {
        error:
          error instanceof Error
            ? error.message
            : "Internal server error.",
      },
      500
    );
  }
});
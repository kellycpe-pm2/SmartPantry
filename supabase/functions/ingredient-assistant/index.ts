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

function sanitizeUnit(raw: unknown): string {
  const val = String(raw ?? "").trim();
  if (!val) {
    throw new Error("AI suggestion is missing a quantity unit.");
  }
  const exact = ALLOWED_UNITS.find(
    (u) => u.toLowerCase() === val.toLowerCase()
  );
  if (exact) return exact;

  const lower = val.toLowerCase();
  if (lower === "ml" || lower === "milliliter" || lower === "milliliters" || lower === "millilitre" || lower === "millilitres") return "mL";
  if (lower === "l" || lower === "liter" || lower === "liters" || lower === "litre" || lower === "litres") return "L";
  if (lower === "kg" || lower === "kilogram" || lower === "kilograms") return "kg";
  if (lower === "g" || lower === "gram" || lower === "grams") return "g";
  throw new Error(`Unsupported quantity unit from AI: ${val}`);
}

function sanitizeUnitQuantity(raw: unknown, unit: string): number {
  const num = Number(raw);
  if (Number.isFinite(num) && num > 0) {
    return Math.round(num * 100) / 100;
  }
  switch (unit) {
    case "kg":
    case "L":
      return 1;
    case "g":
      return 500;
    case "mL":
      return 500;
    default:
      return 100;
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
  "unitQuantity": 100,
  "minExpiryDays": 0,
  "maxExpiryDays": 0,
  "description": "string"
}

Rules:
- Normalize the ingredient name.
- "category" MUST be one of these exact values:
  ${ALLOWED_CATEGORIES.join(", ")}
- "unit" is REQUIRED and MUST be one of these exact values:
  ${ALLOWED_UNITS.join(", ")}
- "unitQuantity" must be a positive number representing a realistic typical package or batch amount for the chosen "unit" (for example, 300 to 500 for "g", 1 for "kg", 250 to 1000 for "mL", 1 for "L") rather than always 1.
- Expiry days must be reasonable whole numbers.
- minExpiryDays must not exceed maxExpiryDays.
- "description" must contain clear, practical storage advice for the ingredient.
- Do not include Markdown.
- Do not include text outside the JSON object.
- "description" must be 1–2 concise sentences covering practical storage advice (where to store such as pantry, fridge, or freezer, how to keep it sealed/fresh, and what to avoid).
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
  const cleanUnitQuantity = sanitizeUnitQuantity(suggestion.unitQuantity, cleanUnit);

  return {
    normalizedName: String(suggestion.normalizedName ?? "").trim(),
    category: cleanCategory,
    unit: cleanUnit,
    unitQuantity: cleanUnitQuantity,
    minExpiryDays: Number(suggestion.minExpiryDays) || 0,
    maxExpiryDays: Number(suggestion.maxExpiryDays) || 0,
    description: String(suggestion.description ?? suggestion.storageAdvice ?? "").trim(),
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

Give friendly, clear and practical answers.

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
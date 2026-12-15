import {ApiError, createShortUrl} from "@/services/urlService"

const created = {
  code: "aB3dE9x",
  shortUrl: "http://localhost:8080/aB3dE9x",
  targetUrl: "https://example.com",
  expiresAt: null,
}

function mockFetch(response: Response | Error) {
  const fetchMock = vi.fn(() =>
    response instanceof Error ? Promise.reject(response) : Promise.resolve(response))
  vi.stubGlobal("fetch", fetchMock)
  return fetchMock
}

function json(body: unknown, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {"Content-Type": "application/json"},
  })
}

describe("createShortUrl", () => {
  afterEach(() => vi.unstubAllGlobals())

  it("posts the request as JSON and returns the created URL", async () => {
    const fetchMock = mockFetch(json(created, 201))

    const result = await createShortUrl({url: "https://example.com", expiresInDays: 7})

    expect(result).toEqual(created)
    expect(fetchMock).toHaveBeenCalledWith("/api/urls", {
      method: "POST",
      headers: {"Content-Type": "application/json"},
      body: JSON.stringify({url: "https://example.com", expiresInDays: 7}),
    })
  })

  it("exposes the field errors of a 400 response", async () => {
    mockFetch(json({
      detail: "Invalid request",
      status: 400,
      errors: {url: "must be a valid http/https URL"},
    }, 400))

    const error = await createShortUrl({url: "ftp://x"}).catch((e) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error.message).toBe("Invalid request")
    expect(error.fieldErrors).toEqual({url: "must be a valid http/https URL"})
  })

  it("falls back to a generic message when the 400 body is not JSON", async () => {
    mockFetch(new Response("<html>Bad Request</html>", {status: 400}))

    const error = await createShortUrl({url: "x"}).catch((e) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error.message).toBe("Invalid request.")
    expect(error.fieldErrors).toEqual({})
  })

  it("turns an unexpected status into a generic ApiError", async () => {
    mockFetch(json({}, 500))

    await expect(createShortUrl({url: "https://example.com"}))
      .rejects.toThrow("Unexpected server error. Please try again.")
  })

  it("turns a network failure into an ApiError", async () => {
    mockFetch(new TypeError("Failed to fetch"))

    const error = await createShortUrl({url: "https://example.com"}).catch((e) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error.message).toBe("Unable to communicate with the server.")
  })
})

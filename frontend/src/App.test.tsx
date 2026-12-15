import {render, screen} from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import App from "@/App"
import {ApiError} from "@/services/urlService"
import * as urlService from "@/services/urlService"

const created = {
  code: "aB3dE9x",
  shortUrl: "http://localhost:5173/aB3dE9x",
  targetUrl: "https://example.com",
  expiresAt: null,
}

const urlInput = () => screen.getByPlaceholderText("https://exemplo.com/pagina-longa")
const daysInput = () => screen.getByPlaceholderText("Expira em (dias), opcional")
const submit = () => screen.getByRole("button", {name: "Encurtar"})

describe("App", () => {
  it("sends the form values and shows the short link", async () => {
    const create = vi.spyOn(urlService, "createShortUrl").mockResolvedValue(created)
    const user = userEvent.setup()
    render(<App/>)

    await user.type(urlInput(), "https://example.com")
    await user.type(daysInput(), "7")
    await user.click(submit())

    expect(create).toHaveBeenCalledWith({url: "https://example.com", expiresInDays: 7})
    const link = await screen.findByRole("link", {name: created.shortUrl})
    // dev patch: the short link is opened on the backend port, not through the Vite proxy
    expect(link).toHaveAttribute("href", "http://localhost:8080/aB3dE9x")
  })

  it("omits expiresInDays when the field is empty", async () => {
    const create = vi.spyOn(urlService, "createShortUrl").mockResolvedValue(created)
    const user = userEvent.setup()
    render(<App/>)

    await user.type(urlInput(), "https://example.com")
    await user.click(submit())

    expect(create).toHaveBeenCalledWith({url: "https://example.com", expiresInDays: undefined})
  })

  it("shows the 400 field errors under each input", async () => {
    vi.spyOn(urlService, "createShortUrl").mockRejectedValue(new ApiError("Invalid request", {
      url: "must be a valid http/https URL",
      expiresInDays: "must be at least 1",
    }))
    const user = userEvent.setup()
    render(<App/>)

    await user.type(urlInput(), "ftp://x")
    await user.type(daysInput(), "0")
    await user.click(submit())

    expect(await screen.findByText("must be a valid http/https URL")).toBeInTheDocument()
    expect(screen.getByText("must be at least 1")).toBeInTheDocument()
    expect(screen.queryByText("Invalid request")).not.toBeInTheDocument()
  })

  it("shows an alert for errors without a field", async () => {
    vi.spyOn(urlService, "createShortUrl")
      .mockRejectedValue(new ApiError("Unable to communicate with the server."))
    const user = userEvent.setup()
    render(<App/>)

    await user.type(urlInput(), "https://example.com")
    await user.click(submit())

    expect(await screen.findByText("Unable to communicate with the server.")).toBeInTheDocument()
  })

  it("copies the short link to the clipboard", async () => {
    vi.spyOn(urlService, "createShortUrl").mockResolvedValue(created)
    const user = userEvent.setup()
    const writeText = vi.spyOn(navigator.clipboard, "writeText")
    render(<App/>)

    await user.type(urlInput(), "https://example.com")
    await user.click(submit())
    await user.click(await screen.findByRole("button", {name: "Copiar"}))

    expect(writeText).toHaveBeenCalledWith(created.shortUrl)
    expect(await screen.findByRole("button", {name: "Copiado!"})).toBeInTheDocument()
  })
})

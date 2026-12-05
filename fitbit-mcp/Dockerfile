FROM node:22-alpine

WORKDIR /app

# Pre-install google-health-fitbit-mcp (Google Health API v4 MCP server for Fitbit Air / Pixel Watch / Aria Air)
RUN npm install -g google-health-fitbit-mcp

EXPOSE 3000

# Mount your authorized tokens.json volume to /root/.google-health-mcp
CMD ["google-health-fitbit-mcp", "--http", "--host", "0.0.0.0", "--port", "3000"]

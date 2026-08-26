using System.Text.Json.Serialization;

namespace HDWristPadCompanion.Models
{
    public class BaseMessage
    {
        [JsonPropertyName("id")]
        public string? Id { get; set; }

        [JsonPropertyName("type")]
        public string? Type { get; set; }
    }

    public class InputMessage : BaseMessage
    {
        [JsonPropertyName("direction")]
        public string? Direction { get; set; }
    }

    public class AckMessage : BaseMessage
    {
        public AckMessage(string id)
        {
            Id = id;
            Type = "ack";
        }
    }
}
